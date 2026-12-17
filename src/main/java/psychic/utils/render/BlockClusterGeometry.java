/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), licensed under GPL-3.0-only.
 */

package psychic.utils.render;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import psychic.renderer.Renderer3D;
import psychic.renderer.ShapeMode;
import psychic.utils.render.color.Color;

import java.util.*;

/**
 * Builds greedy-merged outer faces and collinearly-merged outer edges for connected clusters
 * of voxel positions. Eliminates shared internal faces and redundant box edges for fast,
 * clean rendering in ESP modules.
 */
public final class BlockClusterGeometry {
    private static final int[][] CARDINAL_OFFSETS = {
        {1, 0, 0}, {-1, 0, 0},
        {0, 1, 0}, {0, -1, 0},
        {0, 0, 1}, {0, 0, -1}
    };

    private BlockClusterGeometry() {
    }

    @FunctionalInterface
    public interface Membership {
        boolean contains(int x, int y, int z);
    }

    public record Quad(int axis, int plane, int u1, int v1, int u2, int v2) {
        public void render(Renderer3D renderer, Color sideColor) {
            switch (axis) {
                case 0 -> renderer.quadVertical(plane, v1, u1, plane, v2, u2, sideColor); // X plane: u=z, v=y
                case 1 -> renderer.quadHorizontal(u1, plane, v1, u2, v2, sideColor);      // Y plane: u=x, v=z
                case 2 -> renderer.quadVertical(u1, v1, plane, u2, v2, plane, sideColor); // Z plane: u=x, v=y
            }
        }
    }

    public record Edge(int x1, int y1, int z1, int x2, int y2, int z2) {
        public void render(Renderer3D renderer, Color lineColor) {
            renderer.line(x1, y1, z1, x2, y2, z2, lineColor);
        }
    }

    public static final class Mesh {
        public static final Mesh EMPTY = new Mesh(Collections.emptyList(), Collections.emptyList());

        private final List<Quad> quads;
        private final List<Edge> edges;

        public Mesh(List<Quad> quads, List<Edge> edges) {
            this.quads = quads;
            this.edges = edges;
        }

        public List<Quad> quads() {
            return quads;
        }

        public List<Edge> edges() {
            return edges;
        }

        public boolean isEmpty() {
            return quads.isEmpty() && edges.isEmpty();
        }

        public void render(Renderer3D renderer, Color sideColor, Color lineColor, ShapeMode shapeMode) {
            if (shapeMode.sides()) {
                for (int i = 0, n = quads.size(); i < n; i++) {
                    quads.get(i).render(renderer, sideColor);
                }
            }
            if (shapeMode.lines()) {
                for (int i = 0, n = edges.size(); i < n; i++) {
                    edges.get(i).render(renderer, lineColor);
                }
            }
        }
    }

    /**
     * Splits an arbitrary collection of block positions into 6-connected components.
     */
    public static List<List<BlockPos>> connectedComponents(Collection<BlockPos> positions) {
        if (positions.isEmpty()) return Collections.emptyList();

        LongOpenHashSet remaining = new LongOpenHashSet(positions.size());
        for (BlockPos pos : positions) {
            remaining.add(pos.asLong());
        }

        List<List<BlockPos>> components = new ArrayList<>();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();

        while (!remaining.isEmpty()) {
            long start = remaining.iterator().nextLong();
            remaining.remove(start);
            queue.enqueue(start);

            List<BlockPos> component = new ArrayList<>();
            while (!queue.isEmpty()) {
                long cur = queue.dequeueLong();
                int x = BlockPos.getX(cur);
                int y = BlockPos.getY(cur);
                int z = BlockPos.getZ(cur);
                component.add(new BlockPos(x, y, z));

                for (int[] off : CARDINAL_OFFSETS) {
                    long next = BlockPos.asLong(x + off[0], y + off[1], z + off[2]);
                    if (remaining.remove(next)) {
                        queue.enqueue(next);
                    }
                }
            }

            components.add(component);
        }

        return components;
    }

    public static Mesh build(Collection<BlockPos> positions) {
        if (positions.isEmpty()) return Mesh.EMPTY;

        LongOpenHashSet set = new LongOpenHashSet(positions.size());
        for (BlockPos pos : positions) {
            set.add(pos.asLong());
        }
        return build(positions, (x, y, z) -> set.contains(BlockPos.asLong(x, y, z)));
    }

    /**
     * Builds a greedy-merged quad + collinearly-merged silhouette edge mesh for {@code positions}.
     */
    public static Mesh build(Collection<BlockPos> positions, Membership membership) {
        if (positions.isEmpty()) return Mesh.EMPTY;

        // 6 face buckets: 0=+X, 1=-X, 2=+Y, 3=-Y, 4=+Z, 5=-Z
        // Each maps plane coordinate -> set of packed (u, v) cells.
        @SuppressWarnings("unchecked")
        Int2ObjectMap<LongOpenHashSet>[] slices = new Int2ObjectMap[6];
        for (int i = 0; i < 6; i++) {
            slices[i] = new Int2ObjectOpenHashMap<>();
        }

        // Edge buckets grouped by collinear line key -> sorted list of unit intervals [start, start+1]
        // axis 0 = X-aligned (fixed y, z), axis 1 = Y-aligned (fixed x, z), axis 2 = Z-aligned (fixed x, y)
        Map<Long, List<Integer>> xEdges = new HashMap<>();
        Map<Long, List<Integer>> yEdges = new HashMap<>();
        Map<Long, List<Integer>> zEdges = new HashMap<>();

        for (BlockPos pos : positions) {
            int x = pos.getX();
            int y = pos.getY();
            int z = pos.getZ();

            boolean posX = membership.contains(x + 1, y, z);
            boolean negX = membership.contains(x - 1, y, z);
            boolean posY = membership.contains(x, y + 1, z);
            boolean negY = membership.contains(x, y - 1, z);
            boolean posZ = membership.contains(x, y, z + 1);
            boolean negZ = membership.contains(x, y, z - 1);

            if (!posX) addCell(slices[0], x + 1, z, y);
            if (!negX) addCell(slices[1], x, z, y);
            if (!posY) addCell(slices[2], y + 1, x, z);
            if (!negY) addCell(slices[3], y, x, z);
            if (!posZ) addCell(slices[4], z + 1, x, y);
            if (!negZ) addCell(slices[5], z, x, y);

            // Emit an edge when it lies on a convex corner or a concave inner crease.
            // X-aligned edges (4 per block): (y,z), (y+1,z), (y,z+1), (y+1,z+1)
            if (isOutlineEdge(negY, negZ, membership.contains(x, y - 1, z - 1))) addEdgeSeg(xEdges, y, z, x);
            if (isOutlineEdge(posY, negZ, membership.contains(x, y + 1, z - 1))) addEdgeSeg(xEdges, y + 1, z, x);
            if (isOutlineEdge(negY, posZ, membership.contains(x, y - 1, z + 1))) addEdgeSeg(xEdges, y, z + 1, x);
            if (isOutlineEdge(posY, posZ, membership.contains(x, y + 1, z + 1))) addEdgeSeg(xEdges, y + 1, z + 1, x);

            // Y-aligned edges (4 per block): (x,z), (x+1,z), (x,z+1), (x+1,z+1)
            if (isOutlineEdge(negX, negZ, membership.contains(x - 1, y, z - 1))) addEdgeSeg(yEdges, x, z, y);
            if (isOutlineEdge(posX, negZ, membership.contains(x + 1, y, z - 1))) addEdgeSeg(yEdges, x + 1, z, y);
            if (isOutlineEdge(negX, posZ, membership.contains(x - 1, y, z + 1))) addEdgeSeg(yEdges, x, z + 1, y);
            if (isOutlineEdge(posX, posZ, membership.contains(x + 1, y, z + 1))) addEdgeSeg(yEdges, x + 1, z + 1, y);

            // Z-aligned edges (4 per block): (x,y), (x+1,y), (x,y+1), (x+1,y+1)
            if (isOutlineEdge(negX, negY, membership.contains(x - 1, y - 1, z))) addEdgeSeg(zEdges, x, y, z);
            if (isOutlineEdge(posX, negY, membership.contains(x + 1, y - 1, z))) addEdgeSeg(zEdges, x + 1, y, z);
            if (isOutlineEdge(negX, posY, membership.contains(x - 1, y + 1, z))) addEdgeSeg(zEdges, x, y + 1, z);
            if (isOutlineEdge(posX, posY, membership.contains(x + 1, y + 1, z))) addEdgeSeg(zEdges, x + 1, y + 1, z);
        }

        List<Quad> quads = new ArrayList<>();
        mergeSlices(slices[0], 0, quads);
        mergeSlices(slices[1], 0, quads);
        mergeSlices(slices[2], 1, quads);
        mergeSlices(slices[3], 1, quads);
        mergeSlices(slices[4], 2, quads);
        mergeSlices(slices[5], 2, quads);

        List<Edge> edges = new ArrayList<>();
        mergeEdges(xEdges, 0, edges);
        mergeEdges(yEdges, 1, edges);
        mergeEdges(zEdges, 2, edges);

        return new Mesh(quads, edges);
    }

    private static boolean isOutlineEdge(boolean adjA, boolean adjB, boolean diag) {
        return (!adjA && !adjB) || (adjA && adjB && !diag);
    }

    private static long pack2(int a, int b) {
        return (((long) a) << 32) | (b & 0xFFFFFFFFL);
    }

    private static int unpackFirst(long packed) {
        return (int) (packed >> 32);
    }

    private static int unpackSecond(long packed) {
        return (int) packed;
    }

    private static void addCell(Int2ObjectMap<LongOpenHashSet> sliceMap, int plane, int u, int v) {
        LongOpenHashSet cells = sliceMap.get(plane);
        if (cells == null) {
            cells = new LongOpenHashSet();
            sliceMap.put(plane, cells);
        }
        cells.add(pack2(u, v));
    }

    private static void addEdgeSeg(Map<Long, List<Integer>> bucket, int c1, int c2, int t) {
        bucket.computeIfAbsent(pack2(c1, c2), _ -> new ArrayList<>()).add(t);
    }

    private static void mergeSlices(Int2ObjectMap<LongOpenHashSet> sliceMap, int axis, List<Quad> out) {
        for (Int2ObjectMap.Entry<LongOpenHashSet> entry : sliceMap.int2ObjectEntrySet()) {
            int plane = entry.getIntKey();
            LongOpenHashSet cells = entry.getValue();
            if (cells.isEmpty()) continue;

            // Sort cells in (v, u) order so greedy expansion produces clean, minimal rectangles.
            long[] sorted = cells.toLongArray();
            Arrays.sort(sorted);

            for (long key : sorted) {
                if (!cells.contains(key)) continue;

                int u0 = unpackFirst(key);
                int v0 = unpackSecond(key);

                int uEnd = u0 + 1;
                while (cells.contains(pack2(uEnd, v0))) {
                    uEnd++;
                }

                int vEnd = v0 + 1;
                outer:
                while (true) {
                    for (int u = u0; u < uEnd; u++) {
                        if (!cells.contains(pack2(u, vEnd))) break outer;
                    }
                    vEnd++;
                }

                for (int v = v0; v < vEnd; v++) {
                    for (int u = u0; u < uEnd; u++) {
                        cells.remove(pack2(u, v));
                    }
                }

                out.add(new Quad(axis, plane, u0, v0, uEnd, vEnd));
            }
        }
    }

    private static void mergeEdges(Map<Long, List<Integer>> bucket, int axis, List<Edge> out) {
        for (Map.Entry<Long, List<Integer>> entry : bucket.entrySet()) {
            long packed = entry.getKey();
            int c1 = unpackFirst(packed);
            int c2 = unpackSecond(packed);

            List<Integer> coords = entry.getValue();
            if (coords.isEmpty()) continue;
            Collections.sort(coords);

            int start = coords.getFirst();
            int end = start + 1;

            for (int i = 1, n = coords.size(); i < n; i++) {
                int t = coords.get(i);
                if (t <= end) {
                    if (t + 1 > end) end = t + 1;
                } else {
                    emitEdge(out, axis, c1, c2, start, end);
                    start = t;
                    end = t + 1;
                }
            }
            emitEdge(out, axis, c1, c2, start, end);
        }
    }

    private static void emitEdge(List<Edge> out, int axis, int c1, int c2, int start, int end) {
        switch (axis) {
            case 0 -> out.add(new Edge(start, c1, c2, end, c1, c2)); // X-aligned: c1=y, c2=z
            case 1 -> out.add(new Edge(c1, start, c2, c1, end, c2)); // Y-aligned: c1=x, c2=z
            case 2 -> out.add(new Edge(c1, c2, start, c1, c2, end)); // Z-aligned: c1=x, c2=y
        }
    }
}
