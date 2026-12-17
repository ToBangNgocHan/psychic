/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * High-Speed Chunked GPU ESP Renderer inspired by Lambda Client's ChunkedRenderer & RegionRenderer
 * (https://github.com/lambda-client/lambda), GPL-3.0.
 *
 * Key optimizations for extreme block counts (e.g. all obsidian at 2b2t spawn):
 *  1. Multi-threaded async chunk scanning using O(1) LevelChunkSection palette skipping (hasOnlyAir / maybeHas).
 *  2. Greedy quad merging + collinear silhouette edge merging with cross-chunk boundary culling.
 *  3. Persistent per-chunk GPU vertex & index buffers (GpuBuffer) in chunk-local coordinates:
 *     ZERO per-frame CPU vertex emission and ZERO per-frame CPU->GPU streaming uploads.
 *  4. Single-pass batched rendering: all visible chunks share 1 RenderPass for sides and 1 for lines.
 */

package psychic.systems.modules.render.blockesp;

import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import psychic.events.render.Render3DEvent;
import psychic.renderer.MeshUniforms;
import psychic.renderer.MeteorRenderPipelines;
import psychic.renderer.ShapeMode;
import psychic.utils.Utils;
import psychic.utils.render.BlockClusterGeometry;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.Color;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static psychic.Psychic.mc;

public final class ChunkedBlockGpuRenderer {
    public record BlockVisual(ShapeMode shapeMode, Color sideColor, Color lineColor, boolean tracer, Color tracerColor) {
    }

    public record TracerTarget(double x, double y, double z, Color color) {
    }

    private final ExecutorService workers;
    private final ConcurrentHashMap<Long, ChunkGpuMesh> uploadedChunks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, PendingBuild> pendingUploads = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<Long> uploadQueue = new ConcurrentLinkedDeque<>();
    private final ConcurrentLinkedDeque<Long> dirtyQueue = new ConcurrentLinkedDeque<>();
    private final Set<Long> dirtySet = ConcurrentHashMap.newKeySet();
    private final AtomicInteger generation = new AtomicInteger(0);
    private final List<VisibleChunkDraw> visibleDraws = new ArrayList<>(256);

    private volatile int totalMatchedBlocks = 0;

    public ChunkedBlockGpuRenderer() {
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        this.workers = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "Psychic-HighSpeedESP");
            t.setDaemon(true);
            return t;
        });
    }

    public void markDirty(int chunkX, int chunkZ) {
        long key = ChunkPos.pack(chunkX, chunkZ);
        if (dirtySet.add(key)) {
            dirtyQueue.add(key);
        }
    }

    public void markBlockChanged(int x, int y, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        markDirty(cx, cz);

        int lx = x & 15;
        int lz = z & 15;
        if (lx == 0) markDirty(cx - 1, cz);
        else if (lx == 15) markDirty(cx + 1, cz);
        if (lz == 0) markDirty(cx, cz - 1);
        else if (lz == 15) markDirty(cx, cz + 1);
    }

    public void rebuildAllLoaded() {
        clear();
        if (mc.level == null) return;
        for (ChunkAccess chunk : Utils.chunks()) {
            markDirty(chunk.getPos().x(), chunk.getPos().z());
        }
    }

    public void clear() {
        generation.incrementAndGet();
        dirtyQueue.clear();
        dirtySet.clear();
        uploadQueue.clear();

        for (PendingBuild pending : pendingUploads.values()) {
            pending.free();
        }
        pendingUploads.clear();

        for (ChunkGpuMesh mesh : uploadedChunks.values()) {
            mesh.close();
        }
        uploadedChunks.clear();
        totalMatchedBlocks = 0;
    }

    public void tick(
        Set<Block> targetBlocks,
        boolean clusterMesh,
        boolean useNaturalColor,
        double naturalAlpha,
        int minBrightness,
        int rebuildsPerTick,
        int uploadsPerTick,
        Function<Block, BlockVisual> configLookup
    ) {
        if (mc.level == null || mc.player == null) return;

        // 1. Prune out-of-range chunks
        int viewDist = Utils.getRenderDistance() + 2;
        int playerCx = SectionPos.posToSectionCoord(mc.player.blockPosition().getX());
        int playerCz = SectionPos.posToSectionCoord(mc.player.blockPosition().getZ());

        Iterator<Map.Entry<Long, ChunkGpuMesh>> it = uploadedChunks.entrySet().iterator();
        while (it.hasNext()) {
            ChunkGpuMesh mesh = it.next().getValue();
            if (Math.abs(mesh.chunkX - playerCx) > viewDist || Math.abs(mesh.chunkZ - playerCz) > viewDist) {
                totalMatchedBlocks = Math.max(0, totalMatchedBlocks - mesh.blockCount);
                mesh.close();
                it.remove();
            }
        }

        // 2. Dispatch async chunk scans/mesh builds within tick budget
        int gen = generation.get();
        if (!targetBlocks.isEmpty()) {
            Set<Block> snapshotBlocks = new HashSet<>(targetBlocks);
            int dispatched = 0;
            while (dispatched < rebuildsPerTick) {
                Long key = dirtyQueue.poll();
                if (key == null) break;
                dirtySet.remove(key);

                int cx = ChunkPos.getX(key);
                int cz = ChunkPos.getZ(key);
                if (Math.abs(cx - playerCx) > viewDist || Math.abs(cz - playerCz) > viewDist) continue;

                Level level = mc.level;
                ChunkAccess chunk = level.getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;

                dispatched++;
                workers.submit(() -> buildChunkAsync(
                    gen, level, chunk, cx, cz, snapshotBlocks,
                    clusterMesh, useNaturalColor, naturalAlpha, minBrightness, configLookup
                ));
            }
        }

        // 3. Upload completed off-heap chunk meshes to persistent GPU buffers on main thread
        int uploaded = 0;
        while (uploaded < uploadsPerTick) {
            Long key = uploadQueue.poll();
            if (key == null) break;
            PendingBuild build = pendingUploads.remove(key);
            if (build == null) continue;

            if (build.gen != generation.get()) {
                build.free();
                continue;
            }

            ChunkGpuMesh prev = uploadedChunks.remove(key);
            if (prev != null) {
                totalMatchedBlocks = Math.max(0, totalMatchedBlocks - prev.blockCount);
                prev.close();
            }

            if (build.hasGeometry()) {
                ChunkGpuMesh gpuMesh = build.uploadToGpu();
                uploadedChunks.put(key, gpuMesh);
                totalMatchedBlocks += gpuMesh.blockCount;
            }
            build.free();
            uploaded++;
        }
    }

    public void render(Render3DEvent event, boolean depthTest, boolean drawTracers, int maxTracerDistance) {
        if (uploadedChunks.isEmpty() || mc.level == null) return;

        RenderTarget target = mc.gameRenderer.mainRenderTarget();
        GpuTextureView colorAttachment = target.getColorTextureView();
        GpuTextureView depthAttachment = target.getDepthTextureView();

        Matrix4f baseModelView = new Matrix4f(RenderSystem.getModelViewStack()).mul(event.matrices.last().pose());
        Matrix4f chunkMV = new Matrix4f();

        visibleDraws.clear();
        int maxRangeBlocks = (Utils.getRenderDistance() + 2) * 16;
        double maxRangeSq = (double) maxRangeBlocks * maxRangeBlocks;
        boolean anySides = false;
        boolean anyLines = false;

        for (ChunkGpuMesh mesh : uploadedChunks.values()) {
            double centerDx = (mesh.originX + 8.0) - event.offsetX;
            double centerDz = (mesh.originZ + 8.0) - event.offsetZ;
            if (centerDx * centerDx + centerDz * centerDz > maxRangeSq) continue;

            chunkMV.set(baseModelView).translate(
                (float) (mesh.originX - event.offsetX),
                (float) (mesh.originY - event.offsetY),
                (float) (mesh.originZ - event.offsetZ)
            );

            GpuBufferSlice uniform = MeshUniforms.write(RenderUtils.projection, chunkMV);
            visibleDraws.add(new VisibleChunkDraw(mesh, uniform));
            if (mesh.sideIndexCount > 0) anySides = true;
            if (mesh.lineIndexCount > 0) anyLines = true;
        }

        if (visibleDraws.isEmpty()) return;

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

        // Single RenderPass for ALL visible chunks' filled faces
        if (anySides) {
            RenderPipeline sidePipeline = depthTest ? MeteorRenderPipelines.WORLD_COLORED_DEPTH : MeteorRenderPipelines.WORLD_COLORED;
            try (RenderPass pass = (depthAttachment != null && sidePipeline.wantsDepthTexture())
                ? encoder.createRenderPass(() -> "Psychic BlockESP Sides", colorAttachment, Optional.empty(), depthAttachment, OptionalDouble.empty())
                : encoder.createRenderPass(() -> "Psychic BlockESP Sides", colorAttachment, Optional.empty())) {
                pass.setPipeline(sidePipeline);
                for (int i = 0, n = visibleDraws.size(); i < n; i++) {
                    VisibleChunkDraw draw = visibleDraws.get(i);
                    ChunkGpuMesh m = draw.mesh;
                    if (m.sideIndexCount <= 0 || m.sideVbo == null || m.sideIbo == null) continue;
                    pass.setUniform("MeshData", draw.uniform);
                    pass.setVertexBuffer(0, m.sideVbo.slice());
                    pass.setIndexBuffer(m.sideIbo, IndexType.INT);
                    pass.drawIndexed(m.sideIndexCount, 1, 0, 0, 0);
                }
            }
        }

        // Single RenderPass for ALL visible chunks' outlines
        if (anyLines) {
            RenderPipeline linePipeline = depthTest ? MeteorRenderPipelines.WORLD_COLORED_LINES_DEPTH : MeteorRenderPipelines.WORLD_COLORED_LINES;
            try (RenderPass pass = (depthAttachment != null && linePipeline.wantsDepthTexture())
                ? encoder.createRenderPass(() -> "Psychic BlockESP Lines", colorAttachment, Optional.empty(), depthAttachment, OptionalDouble.empty())
                : encoder.createRenderPass(() -> "Psychic BlockESP Lines", colorAttachment, Optional.empty())) {
                pass.setPipeline(linePipeline);
                for (int i = 0, n = visibleDraws.size(); i < n; i++) {
                    VisibleChunkDraw draw = visibleDraws.get(i);
                    ChunkGpuMesh m = draw.mesh;
                    if (m.lineIndexCount <= 0 || m.lineVbo == null || m.lineIbo == null) continue;
                    pass.setUniform("MeshData", draw.uniform);
                    pass.setVertexBuffer(0, m.lineVbo.slice());
                    pass.setIndexBuffer(m.lineIbo, IndexType.INT);
                    pass.drawIndexed(m.lineIndexCount, 1, 0, 0, 0);
                }
            }
        }

        // Tracers (1 centroid per block group per chunk, capped by maxTracerDistance)
        if (drawTracers && RenderUtils.center != null) {
            Vec3 center = RenderUtils.center;
            double maxTracerSq = (double) maxTracerDistance * maxTracerDistance;
            for (int i = 0, n = visibleDraws.size(); i < n; i++) {
                List<TracerTarget> targets = visibleDraws.get(i).mesh.tracers;
                for (int j = 0, tn = targets.size(); j < tn; j++) {
                    TracerTarget t = targets.get(j);
                    double dx = t.x - event.offsetX;
                    double dy = t.y - event.offsetY;
                    double dz = t.z - event.offsetZ;
                    if (dx * dx + dy * dy + dz * dz > maxTracerSq) continue;
                    event.renderer.line(center.x, center.y, center.z, t.x, t.y, t.z, t.color);
                }
            }
        }
    }

    public int getActiveChunkCount() {
        return uploadedChunks.size();
    }

    public int getTotalBlockCount() {
        return totalMatchedBlocks;
    }

    private void buildChunkAsync(
        int gen,
        Level level,
        ChunkAccess chunk,
        int cx,
        int cz,
        Set<Block> targetBlocks,
        boolean clusterMesh,
        boolean useNaturalColor,
        double naturalAlpha,
        int minBrightness,
        Function<Block, BlockVisual> configLookup
    ) {
        if (gen != generation.get()) return;

        int originX = cx << 4;
        int originY = chunk.getMinY();
        int originZ = cz << 4;
        long chunkKey = ChunkPos.pack(cx, cz);

        Map<Block, List<BlockPos>> matchedByBlock = new IdentityHashMap<>();
        int matchedCount = 0;

        LevelChunkSection[] sections = chunk.getSections();
        for (int sIdx = 0; sIdx < sections.length; sIdx++) {
            if (gen != generation.get()) return;
            LevelChunkSection section = sections[sIdx];
            if (section == null || section.hasOnlyAir()) continue;
            // O(1) palette check skips all 4,096 blocks in sections containing no target blocks
            if (!section.maybeHas(state -> targetBlocks.contains(state.getBlock()))) continue;

            int baseY = originY + (sIdx << 4);
            for (int ly = 0; ly < 16; ly++) {
                int wy = baseY + ly;
                for (int lz = 0; lz < 16; lz++) {
                    int wz = originZ + lz;
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState bs = section.getBlockState(lx, ly, lz);
                        Block b = bs.getBlock();
                        if (targetBlocks.contains(b)) {
                            matchedByBlock.computeIfAbsent(b, _ -> new ArrayList<>(64))
                                .add(new BlockPos(originX + lx, wy, wz));
                            matchedCount++;
                        }
                    }
                }
            }
        }

        if (matchedCount == 0) {
            PendingBuild empty = new PendingBuild(gen, cx, cz, originX, originY, originZ, 0, null, null, 0, null, null, 0, Collections.emptyList());
            PendingBuild old = pendingUploads.put(chunkKey, empty);
            if (old != null) old.free();
            uploadQueue.add(chunkKey);
            return;
        }

        LocalMeshBuilder sideBuilder = new LocalMeshBuilder();
        LocalMeshBuilder lineBuilder = new LocalMeshBuilder();
        List<TracerTarget> chunkTracers = new ArrayList<>(matchedByBlock.size());
        BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();

        for (Map.Entry<Block, List<BlockPos>> entry : matchedByBlock.entrySet()) {
            if (gen != generation.get()) {
                sideBuilder.free();
                lineBuilder.free();
                return;
            }

            Block block = entry.getKey();
            List<BlockPos> positions = entry.getValue();
            BlockVisual visual = resolveVisual(level, block, positions.getFirst(), useNaturalColor, naturalAlpha, minBrightness, configLookup);

            if (visual.tracer) {
                double sumX = 0, sumY = 0, sumZ = 0;
                for (int i = 0, n = positions.size(); i < n; i++) {
                    BlockPos p = positions.get(i);
                    sumX += p.getX() + 0.5;
                    sumY += p.getY() + 0.5;
                    sumZ += p.getZ() + 0.5;
                }
                double inv = 1.0 / positions.size();
                chunkTracers.add(new TracerTarget(sumX * inv, sumY * inv, sumZ * inv, visual.tracerColor));
            }

            LongOpenHashSet localSet = new LongOpenHashSet(positions.size());
            for (int i = 0, n = positions.size(); i < n; i++) {
                localSet.add(positions.get(i).asLong());
            }

            BlockClusterGeometry.Membership membership = (x, y, z) -> {
                if ((x >> 4) == cx && (z >> 4) == cz) {
                    return localSet.contains(BlockPos.asLong(x, y, z));
                }
                // Cross-chunk neighbor check eliminates ugly chunk-seam walls/edges
                neighborPos.set(x, y, z);
                return level.getBlockState(neighborPos).is(block);
            };

            if (clusterMesh) {
                BlockClusterGeometry.Mesh mesh = BlockClusterGeometry.build(positions, membership);
                if (visual.shapeMode.sides()) {
                    List<BlockClusterGeometry.Quad> quads = mesh.quads();
                    for (int i = 0, n = quads.size(); i < n; i++) {
                        BlockClusterGeometry.Quad q = quads.get(i);
                        emitQuad(sideBuilder, q, originX, originY, originZ, visual.sideColor);
                    }
                }
                if (visual.shapeMode.lines()) {
                    List<BlockClusterGeometry.Edge> edges = mesh.edges();
                    for (int i = 0, n = edges.size(); i < n; i++) {
                        BlockClusterGeometry.Edge e = edges.get(i);
                        lineBuilder.line(
                            e.x1() - originX, e.y1() - originY, e.z1() - originZ,
                            e.x2() - originX, e.y2() - originY, e.z2() - originZ,
                            visual.lineColor
                        );
                    }
                }
            } else {
                // Fast face-culled per-block emission without greedy merging
                for (int i = 0, n = positions.size(); i < n; i++) {
                    BlockPos p = positions.get(i);
                    int x = p.getX(), y = p.getY(), z = p.getZ();
                    float lx = x - originX, ly = y - originY, lz = z - originZ;

                    if (visual.shapeMode.sides()) {
                        if (!membership.contains(x + 1, y, z)) sideBuilder.quad(lx + 1, ly, lz, lx + 1, ly + 1, lz, lx + 1, ly + 1, lz + 1, lx + 1, ly, lz + 1, visual.sideColor);
                        if (!membership.contains(x - 1, y, z)) sideBuilder.quad(lx, ly, lz, lx, ly, lz + 1, lx, ly + 1, lz + 1, lx, ly + 1, lz, visual.sideColor);
                        if (!membership.contains(x, y + 1, z)) sideBuilder.quad(lx, ly + 1, lz, lx, ly + 1, lz + 1, lx + 1, ly + 1, lz + 1, lx + 1, ly + 1, lz, visual.sideColor);
                        if (!membership.contains(x, y - 1, z)) sideBuilder.quad(lx, ly, lz, lx + 1, ly, lz, lx + 1, ly, lz + 1, lx, ly, lz + 1, visual.sideColor);
                        if (!membership.contains(x, y, z + 1)) sideBuilder.quad(lx, ly, lz + 1, lx + 1, ly, lz + 1, lx + 1, ly + 1, lz + 1, lx, ly + 1, lz + 1, visual.sideColor);
                        if (!membership.contains(x, y, z - 1)) sideBuilder.quad(lx, ly, lz, lx, ly + 1, lz, lx + 1, ly + 1, lz, lx + 1, ly, lz, visual.sideColor);
                    }
                    if (visual.shapeMode.lines()) {
                        emitBoxLines(lineBuilder, lx, ly, lz, visual.lineColor);
                    }
                }
            }
        }

        PendingBuild build = new PendingBuild(
            gen, cx, cz, originX, originY, originZ, matchedCount,
            sideBuilder.detachVertices(), sideBuilder.detachIndices(), sideBuilder.indexCount,
            lineBuilder.detachVertices(), lineBuilder.detachIndices(), lineBuilder.indexCount,
            chunkTracers
        );

        PendingBuild old = pendingUploads.put(chunkKey, build);
        if (old != null) old.free();
        uploadQueue.add(chunkKey);
    }

    private BlockVisual resolveVisual(
        Level level,
        Block block,
        BlockPos samplePos,
        boolean useNaturalColor,
        double naturalAlpha,
        int minBrightness,
        Function<Block, BlockVisual> configLookup
    ) {
        BlockVisual base = configLookup.apply(block);
        if (!useNaturalColor) return base;

        int rgb = block.defaultBlockState().getMapColor(level, samplePos).col;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        // Lambda Search.kt ensureMinBrightness: makes dark blocks like Obsidian vividly readable
        int maxChan = Math.max(r, Math.max(g, b));
        if (minBrightness > 0 && maxChan < minBrightness) {
            if (maxChan == 0) {
                r = minBrightness;
                g = minBrightness;
                b = minBrightness;
            } else {
                float scale = minBrightness / (float) maxChan;
                r = Math.min(255, Math.round(r * scale));
                g = Math.min(255, Math.round(g * scale));
                b = Math.min(255, Math.round(b * scale));
            }
        }

        int fillAlpha = Math.max(10, Math.min(255, (int) Math.round(naturalAlpha * 255.0)));
        Color line = new Color(r, g, b, 220);
        Color side = new Color(r, g, b, fillAlpha);
        Color tracer = new Color(r, g, b, 200);
        return new BlockVisual(base.shapeMode, side, line, base.tracer, tracer);
    }

    private static void emitQuad(LocalMeshBuilder out, BlockClusterGeometry.Quad q, int ox, int oy, int oz, Color c) {
        switch (q.axis()) {
            case 0 -> { // X plane: u=z, v=y
                float x = q.plane() - ox;
                float y1 = q.v1() - oy, y2 = q.v2() - oy;
                float z1 = q.u1() - oz, z2 = q.u2() - oz;
                out.quad(x, y1, z1, x, y2, z1, x, y2, z2, x, y1, z2, c);
            }
            case 1 -> { // Y plane: u=x, v=z
                float y = q.plane() - oy;
                float x1 = q.u1() - ox, x2 = q.u2() - ox;
                float z1 = q.v1() - oz, z2 = q.v2() - oz;
                out.quad(x1, y, z1, x1, y, z2, x2, y, z2, x2, y, z1, c);
            }
            case 2 -> { // Z plane: u=x, v=y
                float z = q.plane() - oz;
                float x1 = q.u1() - ox, x2 = q.u2() - ox;
                float y1 = q.v1() - oy, y2 = q.v2() - oy;
                out.quad(x1, y1, z, x1, y2, z, x2, y2, z, x2, y1, z, c);
            }
        }
    }

    private static void emitBoxLines(LocalMeshBuilder out, float x, float y, float z, Color c) {
        float x2 = x + 1, y2 = y + 1, z2 = z + 1;
        out.line(x, y, z, x2, y, z, c);
        out.line(x2, y, z, x2, y, z2, c);
        out.line(x2, y, z2, x, y, z2, c);
        out.line(x, y, z2, x, y, z, c);

        out.line(x, y2, z, x2, y2, z, c);
        out.line(x2, y2, z, x2, y2, z2, c);
        out.line(x2, y2, z2, x, y2, z2, c);
        out.line(x, y2, z2, x, y2, z, c);

        out.line(x, y, z, x, y2, z, c);
        out.line(x2, y, z, x2, y2, z, c);
        out.line(x2, y, z2, x2, y2, z2, c);
        out.line(x, y, z2, x, y2, z2, c);
    }

    private record VisibleChunkDraw(ChunkGpuMesh mesh, GpuBufferSlice uniform) {
    }

    private static final class ChunkGpuMesh {
        final int chunkX, chunkZ;
        final int originX, originY, originZ;
        final int blockCount;
        final GpuBuffer sideVbo, sideIbo;
        final int sideIndexCount;
        final GpuBuffer lineVbo, lineIbo;
        final int lineIndexCount;
        final List<TracerTarget> tracers;

        ChunkGpuMesh(
            int chunkX, int chunkZ, int originX, int originY, int originZ, int blockCount,
            GpuBuffer sideVbo, GpuBuffer sideIbo, int sideIndexCount,
            GpuBuffer lineVbo, GpuBuffer lineIbo, int lineIndexCount,
            List<TracerTarget> tracers
        ) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.blockCount = blockCount;
            this.sideVbo = sideVbo;
            this.sideIbo = sideIbo;
            this.sideIndexCount = sideIndexCount;
            this.lineVbo = lineVbo;
            this.lineIbo = lineIbo;
            this.lineIndexCount = lineIndexCount;
            this.tracers = tracers;
        }

        void close() {
            if (sideVbo != null) sideVbo.close();
            if (sideIbo != null) sideIbo.close();
            if (lineVbo != null) lineVbo.close();
            if (lineIbo != null) lineIbo.close();
        }
    }

    private static final class PendingBuild {
        final int gen;
        final int chunkX, chunkZ;
        final int originX, originY, originZ;
        final int blockCount;
        ByteBuffer sideVerts, sideIndices;
        final int sideIndexCount;
        ByteBuffer lineVerts, lineIndices;
        final int lineIndexCount;
        final List<TracerTarget> tracers;

        PendingBuild(
            int gen, int chunkX, int chunkZ, int originX, int originY, int originZ, int blockCount,
            ByteBuffer sideVerts, ByteBuffer sideIndices, int sideIndexCount,
            ByteBuffer lineVerts, ByteBuffer lineIndices, int lineIndexCount,
            List<TracerTarget> tracers
        ) {
            this.gen = gen;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.blockCount = blockCount;
            this.sideVerts = sideVerts;
            this.sideIndices = sideIndices;
            this.sideIndexCount = sideIndexCount;
            this.lineVerts = lineVerts;
            this.lineIndices = lineIndices;
            this.lineIndexCount = lineIndexCount;
            this.tracers = tracers;
        }

        boolean hasGeometry() {
            return sideIndexCount > 0 || lineIndexCount > 0 || !tracers.isEmpty();
        }

        ChunkGpuMesh uploadToGpu() {
            GpuBuffer sVbo = null, sIbo = null, lVbo = null, lIbo = null;
            if (sideIndexCount > 0 && sideVerts != null && sideIndices != null) {
                sVbo = RenderSystem.getDevice().createBuffer(() -> "Psychic BlockESP Side VBO", GpuBuffer.USAGE_VERTEX, sideVerts);
                sIbo = RenderSystem.getDevice().createBuffer(() -> "Psychic BlockESP Side IBO", GpuBuffer.USAGE_INDEX, sideIndices);
            }
            if (lineIndexCount > 0 && lineVerts != null && lineIndices != null) {
                lVbo = RenderSystem.getDevice().createBuffer(() -> "Psychic BlockESP Line VBO", GpuBuffer.USAGE_VERTEX, lineVerts);
                lIbo = RenderSystem.getDevice().createBuffer(() -> "Psychic BlockESP Line IBO", GpuBuffer.USAGE_INDEX, lineIndices);
            }
            return new ChunkGpuMesh(chunkX, chunkZ, originX, originY, originZ, blockCount, sVbo, sIbo, sideIndexCount, lVbo, lIbo, lineIndexCount, tracers);
        }

        void free() {
            if (sideVerts != null) { MemoryUtil.memFree(sideVerts); sideVerts = null; }
            if (sideIndices != null) { MemoryUtil.memFree(sideIndices); sideIndices = null; }
            if (lineVerts != null) { MemoryUtil.memFree(lineVerts); lineVerts = null; }
            if (lineIndices != null) { MemoryUtil.memFree(lineIndices); lineIndices = null; }
        }
    }

    /**
     * Compact off-heap POSITION_COLOR (16 bytes/vertex) + INT index builder for background threads.
     */
    private static final class LocalMeshBuilder {
        private static final int VERTEX_BYTES = 16; // 3 floats + 4 ubytes RGBA
        private ByteBuffer verts;
        private ByteBuffer inds;
        private int vertexCount;
        private int indexCount;

        private void ensure(int addVerts, int addInds) {
            int neededVertBytes = (vertexCount + addVerts) * VERTEX_BYTES;
            if (verts == null) {
                verts = MemoryUtil.memAlloc(Math.max(4096, neededVertBytes));
            } else if (neededVertBytes > verts.capacity()) {
                int newCap = Math.max(verts.capacity() * 2, neededVertBytes);
                verts = MemoryUtil.memRealloc(verts, newCap);
            }

            int neededIndBytes = (indexCount + addInds) * 4;
            if (inds == null) {
                inds = MemoryUtil.memAlloc(Math.max(2048, neededIndBytes));
            } else if (neededIndBytes > inds.capacity()) {
                int newCap = Math.max(inds.capacity() * 2, neededIndBytes);
                inds = MemoryUtil.memRealloc(inds, newCap);
            }
        }

        private int putVertex(float x, float y, float z, Color c) {
            long p = MemoryUtil.memAddress(verts) + (long) vertexCount * VERTEX_BYTES;
            MemoryUtil.memPutFloat(p, x);
            MemoryUtil.memPutFloat(p + 4, y);
            MemoryUtil.memPutFloat(p + 8, z);
            MemoryUtil.memPutByte(p + 12, (byte) c.r);
            MemoryUtil.memPutByte(p + 13, (byte) c.g);
            MemoryUtil.memPutByte(p + 14, (byte) c.b);
            MemoryUtil.memPutByte(p + 15, (byte) c.a);
            return vertexCount++;
        }

        void quad(float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4, Color c) {
            ensure(4, 6);
            int i1 = putVertex(x1, y1, z1, c);
            int i2 = putVertex(x2, y2, z2, c);
            int i3 = putVertex(x3, y3, z3, c);
            int i4 = putVertex(x4, y4, z4, c);

            long ip = MemoryUtil.memAddress(inds) + (long) indexCount * 4L;
            MemoryUtil.memPutInt(ip, i1);
            MemoryUtil.memPutInt(ip + 4, i2);
            MemoryUtil.memPutInt(ip + 8, i3);
            MemoryUtil.memPutInt(ip + 12, i3);
            MemoryUtil.memPutInt(ip + 16, i4);
            MemoryUtil.memPutInt(ip + 20, i1);
            indexCount += 6;
        }

        void line(float x1, float y1, float z1, float x2, float y2, float z2, Color c) {
            ensure(2, 2);
            int i1 = putVertex(x1, y1, z1, c);
            int i2 = putVertex(x2, y2, z2, c);

            long ip = MemoryUtil.memAddress(inds) + (long) indexCount * 4L;
            MemoryUtil.memPutInt(ip, i1);
            MemoryUtil.memPutInt(ip + 4, i2);
            indexCount += 2;
        }

        ByteBuffer detachVertices() {
            if (verts == null || indexCount == 0) {
                if (verts != null) { MemoryUtil.memFree(verts); verts = null; }
                return null;
            }
            verts.position(0).limit(vertexCount * VERTEX_BYTES);
            ByteBuffer out = verts;
            verts = null;
            return out;
        }

        ByteBuffer detachIndices() {
            if (inds == null || indexCount == 0) {
                if (inds != null) { MemoryUtil.memFree(inds); inds = null; }
                return null;
            }
            inds.position(0).limit(indexCount * 4);
            ByteBuffer out = inds;
            inds = null;
            return out;
        }

        void free() {
            if (verts != null) { MemoryUtil.memFree(verts); verts = null; }
            if (inds != null) { MemoryUtil.memFree(inds); inds = null; }
        }
    }
}
