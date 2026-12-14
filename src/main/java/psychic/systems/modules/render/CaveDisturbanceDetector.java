/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's CaveDisturbanceDetector.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import psychic.events.game.GameLeftEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.ChunkDataEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.SettingColor;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CaveDisturbanceDetector extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<List<Block>> markerBlocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("marker-blocks")
        .description("Unnatural blocks underground that indicate player activity in caves.")
        .defaultValue(
            Blocks.TORCH,
            Blocks.WALL_TORCH,
            Blocks.SOUL_TORCH,
            Blocks.CRAFTING_TABLE,
            Blocks.FURNACE,
            Blocks.COBBLESTONE,
            Blocks.LADDER
        )
        .build()
    );

    private final Setting<Integer> maxY = sgGeneral.add(new IntSetting.Builder()
        .name("max-y")
        .description("Only detect disturbances below this Y-level.")
        .defaultValue(48)
        .sliderRange(-64, 128)
        .build()
    );

    private final Setting<Integer> maxMarkersPerChunk = sgGeneral.add(new IntSetting.Builder()
        .name("max-per-chunk")
        .description("Cap highlights per chunk to avoid lag in large bases.")
        .defaultValue(16)
        .min(1)
        .sliderRange(1, 64)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How disturbance highlights are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color for cave disturbance blocks.")
        .defaultValue(new SettingColor(60, 210, 255, 70))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color for cave disturbance blocks.")
        .defaultValue(new SettingColor(80, 225, 255, 230))
        .build()
    );

    private final Map<ChunkPos, List<BlockPos>> disturbances = new ConcurrentHashMap<>();

    public CaveDisturbanceDetector() {
        super(Categories.Render, "cave-disturbance-detector", "Highlights player-placed torches and unnatural blocks inside underground caves.");
    }

    @Override
    public void onActivate() {
        disturbances.clear();
        if (mc.level != null && mc.player != null) {
            int radius = Math.min(8, mc.options.renderDistance().get());
            ChunkPos center = mc.player.chunkPosition();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = mc.level.getChunkSource().getChunkNow(center.x() + dx, center.z() + dz);
                    if (chunk != null) scanChunk(chunk);
                }
            }
        }
    }

    @Override
    public void onDeactivate() {
        disturbances.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        disturbances.clear();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (event.chunk() != null) scanChunk(event.chunk());
    }

    private void scanChunk(LevelChunk chunk) {
        List<Block> blocks = markerBlocks.get();
        if (blocks.isEmpty()) return;
        Set<Block> targetSet = new HashSet<>(blocks);

        ChunkPos chunkPos = chunk.getPos();
        int minY = chunk.getMinY();
        int cap = maxMarkersPerChunk.get();
        int yLimit = maxY.get();
        List<BlockPos> found = new ArrayList<>();

        LevelChunkSection[] sections = chunk.getSections();
        for (int sIdx = 0; sIdx < sections.length; sIdx++) {
            LevelChunkSection section = sections[sIdx];
            if (section == null || section.hasOnlyAir()) continue;
            int sectionBaseY = minY + sIdx * 16;
            if (sectionBaseY > yLimit) break;

            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    int worldY = sectionBaseY + y;
                    if (worldY > yLimit) continue;
                    for (int z = 0; z < 16; z++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (targetSet.contains(state.getBlock())) {
                            found.add(new BlockPos(chunkPos.getMinBlockX() + x, worldY, chunkPos.getMinBlockZ() + z));
                            if (found.size() >= cap) {
                                disturbances.put(chunkPos, found);
                                return;
                            }
                        }
                    }
                }
            }
        }

        if (!found.isEmpty()) {
            disturbances.put(chunkPos, found);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        for (List<BlockPos> list : disturbances.values()) {
            for (BlockPos pos : list) {
                event.renderer.box(pos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
            }
        }
    }

    @Override
    public String getInfoString() {
        int total = 0;
        for (List<BlockPos> list : disturbances.values()) total += list.size();
        return String.valueOf(total);
    }
}
