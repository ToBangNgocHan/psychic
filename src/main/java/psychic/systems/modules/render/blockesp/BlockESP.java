/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with Lambda-style High-Speed Chunked GPU ESP:
 * persistent per-chunk GPU buffers, O(1) LevelChunkSection palette skipping,
 * greedy face + edge meshing with cross-chunk culling, single-pass batched rendering,
 * and automatic natural block coloring with minimum brightness boosting.
 */

package psychic.systems.modules.render.blockesp;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.dimension.DimensionType;
import psychic.events.render.Render3DEvent;
import psychic.events.world.BlockUpdateEvent;
import psychic.events.world.ChunkDataEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.Utils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.RainbowColors;
import psychic.utils.render.color.SettingColor;

import java.util.*;

public class BlockESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Natural Color");
    private final SettingGroup sgPerformance = settings.createGroup("High-Speed GPU");

    // General

    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("blocks")
        .description("Blocks to search for.")
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    private final Setting<ESPBlockData> defaultBlockConfig = sgGeneral.add(new GenericSetting.Builder<ESPBlockData>()
        .name("default-block-config")
        .description("Default block config.")
        .defaultValue(
            new ESPBlockData(
                ShapeMode.Lines,
                new SettingColor(0, 255, 200),
                new SettingColor(0, 255, 200, 25),
                true,
                new SettingColor(0, 255, 200, 125)
            )
        )
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    private final Setting<Map<Block, ESPBlockData>> blockConfigs = sgGeneral.add(new BlockDataSetting.Builder<ESPBlockData>()
        .name("block-configs")
        .description("Config for each block.")
        .defaultData(defaultBlockConfig)
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    private final Setting<Boolean> tracers = sgGeneral.add(new BoolSetting.Builder()
        .name("tracers")
        .description("Renders tracer lines to matched block clusters per chunk.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> maxTracerDistance = sgGeneral.add(new IntSetting.Builder()
        .name("max-tracer-distance")
        .description("Maximum distance (blocks) to draw tracers.")
        .defaultValue(128)
        .range(16, 512)
        .sliderRange(32, 256)
        .visible(tracers::get)
        .build()
    );

    private final Setting<Boolean> clusterMesh = sgGeneral.add(new BoolSetting.Builder()
        .name("cluster-mesh")
        .description("Greedy-merges adjacent blocks into minimal outer faces and silhouette edges (essential for extreme densities like 2b2t spawn obsidian).")
        .defaultValue(true)
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    private final Setting<Boolean> depthTest = sgGeneral.add(new BoolSetting.Builder()
        .name("depth-test")
        .description("Occludes blocks behind terrain instead of drawing through walls.")
        .defaultValue(false)
        .build()
    );

    // Natural Color (Lambda Search.kt style)

    private final Setting<Boolean> useNaturalColor = sgColors.add(new BoolSetting.Builder()
        .name("use-natural-color")
        .description("Colors each block automatically from its Minecraft map color with brightness boosting (Lambda Search style).")
        .defaultValue(false)
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    private final Setting<Double> naturalColorAlpha = sgColors.add(new DoubleSetting.Builder()
        .name("natural-fill-alpha")
        .description("Fill opacity when Natural Color is enabled.")
        .defaultValue(0.30)
        .range(0.05, 1.0)
        .sliderRange(0.10, 0.80)
        .decimalPlaces(2)
        .visible(useNaturalColor::get)
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    private final Setting<Integer> minNaturalBrightness = sgColors.add(new IntSetting.Builder()
        .name("min-brightness")
        .description("Minimum RGB brightness so dark blocks like Obsidian remain vivid.")
        .defaultValue(150)
        .range(0, 255)
        .sliderRange(0, 255)
        .visible(useNaturalColor::get)
        .onChanged(_ -> {
            if (isActive() && Utils.canUpdate()) rebuildGpuMeshes();
        })
        .build()
    );

    // High-Speed GPU Tuning

    private final Setting<Integer> rebuildsPerTick = sgPerformance.add(new IntSetting.Builder()
        .name("rebuilds-per-tick")
        .description("Maximum chunks queued for async greedy-meshing per tick.")
        .defaultValue(4)
        .range(1, 16)
        .sliderRange(1, 12)
        .build()
    );

    private final Setting<Integer> uploadsPerTick = sgPerformance.add(new IntSetting.Builder()
        .name("uploads-per-tick")
        .description("Maximum built chunk meshes uploaded to persistent GPU buffers per tick.")
        .defaultValue(8)
        .range(1, 32)
        .sliderRange(2, 16)
        .build()
    );

    // Kept for legacy compatibility with ESPChunk/ESPBlock/ESPGroup classes if referenced externally
    private final Long2ObjectMap<ESPChunk> chunks = new Long2ObjectOpenHashMap<>();
    private final Set<ESPGroup> groups = new ReferenceOpenHashSet<>();

    private final ChunkedBlockGpuRenderer gpuRenderer = new ChunkedBlockGpuRenderer();
    private final Set<Block> targetBlockSet = new HashSet<>();
    private DimensionType lastDimension;

    public BlockESP() {
        super(Categories.Render, "block-esp", "High-Speed Chunked GPU Block ESP capable of rendering extreme block densities without frame drops.", "search");

        RainbowColors.register(this::onTickRainbow);
    }

    @Override
    public void onActivate() {
        refreshTargetSet();
        gpuRenderer.rebuildAllLoaded();
        if (mc.level != null) lastDimension = mc.level.dimensionType();
    }

    @Override
    public void onDeactivate() {
        gpuRenderer.clear();
        synchronized (chunks) {
            chunks.clear();
            groups.clear();
        }
    }

    private void refreshTargetSet() {
        targetBlockSet.clear();
        targetBlockSet.addAll(blocks.get());
    }

    private void rebuildGpuMeshes() {
        refreshTargetSet();
        gpuRenderer.rebuildAllLoaded();
    }

    private void onTickRainbow() {
        if (!isActive()) return;

        defaultBlockConfig.get().tickRainbow();
        for (ESPBlockData blockData : blockConfigs.get().values()) blockData.tickRainbow();
    }

    ESPBlockData getBlockData(Block block) {
        ESPBlockData blockData = blockConfigs.get().get(block);
        return blockData == null ? defaultBlockConfig.get() : blockData;
    }

    public ESPBlock getBlock(int x, int y, int z) {
        ESPChunk chunk = chunks.get(ChunkPos.pack(x >> 4, z >> 4));
        return chunk == null ? null : chunk.get(x, y, z);
    }

    public ESPGroup newGroup(Block block) {
        synchronized (chunks) {
            ESPGroup group = new ESPGroup(block);
            groups.add(group);
            return group;
        }
    }

    public void removeGroup(ESPGroup group) {
        synchronized (chunks) {
            groups.remove(group);
        }
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        ChunkPos pos = event.chunk().getPos();
        gpuRenderer.markDirty(pos.x(), pos.z());
        // Mark neighbors dirty so cross-chunk faces cull seamlessly as new chunks arrive
        gpuRenderer.markDirty(pos.x() - 1, pos.z());
        gpuRenderer.markDirty(pos.x() + 1, pos.z());
        gpuRenderer.markDirty(pos.x(), pos.z() - 1);
        gpuRenderer.markDirty(pos.x(), pos.z() + 1);
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        Block oldB = event.oldState.getBlock();
        Block newB = event.newState.getBlock();
        if (oldB == newB) return;

        if (targetBlockSet.contains(oldB) || targetBlockSet.contains(newB)) {
            gpuRenderer.markBlockChanged(event.pos.getX(), event.pos.getY(), event.pos.getZ());
        }
    }

    @EventHandler
    private void onPostTick(TickEvent.Post event) {
        if (mc.level == null) return;

        DimensionType dimension = mc.level.dimensionType();
        if (lastDimension != dimension) {
            onActivate();
            return;
        }
        lastDimension = dimension;

        gpuRenderer.tick(
            targetBlockSet,
            clusterMesh.get(),
            useNaturalColor.get(),
            naturalColorAlpha.get(),
            minNaturalBrightness.get(),
            rebuildsPerTick.get(),
            uploadsPerTick.get(),
            block -> {
                ESPBlockData data = getBlockData(block);
                return new ChunkedBlockGpuRenderer.BlockVisual(
                    data.shapeMode,
                    new Color(data.sideColor),
                    new Color(data.lineColor),
                    data.tracer,
                    new Color(data.tracerColor)
                );
            }
        );
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        gpuRenderer.render(event, depthTest.get(), tracers.get(), maxTracerDistance.get());
    }

    @Override
    public String getInfoString() {
        return gpuRenderer.getTotalBlockCount() + " (" + gpuRenderer.getActiveChunkCount() + "c)";
    }
}
