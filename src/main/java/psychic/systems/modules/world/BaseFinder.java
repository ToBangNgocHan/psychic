/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's BaseFinder.
 */

package psychic.systems.modules.world;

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
import psychic.utils.render.NotificationManager;
import psychic.utils.render.color.SettingColor;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class BaseFinder extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<List<Block>> signatureBlocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("signature-blocks")
        .description("Player-placed blocks that indicate a base.")
        .defaultValue(
            Blocks.CHEST,
            Blocks.TRAPPED_CHEST,
            Blocks.ENDER_CHEST,
            Blocks.SHULKER_BOX,
            Blocks.CRAFTING_TABLE,
            Blocks.FURNACE,
            Blocks.BLAST_FURNACE,
            Blocks.ENCHANTING_TABLE,
            Blocks.ANVIL,
            Blocks.BEACON,
            Blocks.NETHER_PORTAL,
            Blocks.HOPPER,
            Blocks.BREWING_STAND
        )
        .build()
    );

    private final Setting<Integer> minBlockCount = sgGeneral.add(new IntSetting.Builder()
        .name("min-blocks")
        .description("Minimum signature blocks in a chunk to classify it as a base.")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 30)
        .build()
    );

    private final Setting<Boolean> chatAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-alert")
        .description("Logs discovered base coordinates in chat.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> toastAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("toast-alert")
        .description("Shows a Psychic toast notification when a base chunk is discovered.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> renderY = sgRender.add(new IntSetting.Builder()
        .name("render-y")
        .description("Y level to draw the base chunk highlight plane.")
        .defaultValue(64)
        .sliderRange(-64, 320)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the base chunk highlight is rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color for detected base chunks.")
        .defaultValue(new SettingColor(255, 175, 40, 75))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color for detected base chunks.")
        .defaultValue(new SettingColor(255, 195, 60, 230))
        .build()
    );

    private final Map<ChunkPos, Integer> foundBases = new ConcurrentHashMap<>();

    public BaseFinder() {
        super(Categories.World, "base-finder", "Scans loaded chunks for clusters of player-placed blocks that indicate bases.");
    }

    @Override
    public void onActivate() {
        foundBases.clear();
        if (mc.level != null && mc.player != null) {
            int radius = mc.options.renderDistance().get();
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
        foundBases.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        foundBases.clear();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (event.chunk() != null) scanChunk(event.chunk());
    }

    private void scanChunk(LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        if (foundBases.containsKey(pos)) return;

        List<Block> targets = signatureBlocks.get();
        if (targets.isEmpty()) return;
        Set<Block> targetSet = new HashSet<>(targets);

        int count = 0;
        int minRequired = minBlockCount.get();
        LevelChunkSection[] sections = chunk.getSections();

        for (LevelChunkSection section : sections) {
            if (section == null || section.hasOnlyAir()) continue;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (targetSet.contains(state.getBlock())) {
                            count++;
                        }
                    }
                }
            }
        }

        if (count >= minRequired) {
            foundBases.put(pos, count);
            int bx = pos.getMiddleBlockX();
            int bz = pos.getMiddleBlockZ();
            if (chatAlert.get()) {
                info("Possible base found at (highlight)%d, %d(default) (%d signature blocks).", bx, bz, count);
            }
            if (toastAlert.get()) {
                NotificationManager.post("Base Finder", "Base at " + bx + ", " + bz + " (" + count + " blocks)", NotificationManager.Type.WARNING, 4500L);
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        double y = renderY.get();
        for (ChunkPos pos : foundBases.keySet()) {
            event.renderer.sideHorizontal(
                pos.getMinBlockX(), y, pos.getMinBlockZ(),
                pos.getMaxBlockX() + 1, pos.getMaxBlockZ() + 1,
                sideColor.get(), lineColor.get(), shapeMode.get()
            );
        }
    }

    @Override
    public String getInfoString() {
        return String.valueOf(foundBases.size());
    }
}
