/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's NewerNewChunks & meteor-rejects' NewChunks.
 */

package psychic.systems.modules.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.ChunkDataEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.SettingColor;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class NewerNewChunks extends Module {
    private static final Direction[] HORIZONTAL_DIRS = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> detectLiquidFlow = sgGeneral.add(new BoolSetting.Builder()
        .name("liquid-flow-detect")
        .description("Detects newly generated chunks by identifying flowing liquids on chunk load.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> detectBlockUpdates = sgGeneral.add(new BoolSetting.Builder()
        .name("block-update-detect")
        .description("Flags chunks where flowing fluids update after chunk load.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> detectCopperAndDeepslate = sgGeneral.add(new BoolSetting.Builder()
        .name("modern-block-detect")
        .description("Marks chunks containing 1.18+ generation blocks (deepslate, copper, tuff) as modern.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> clearOnDimensionChange = sgGeneral.add(new BoolSetting.Builder()
        .name("clear-on-dim-change")
        .description("Clears cached chunk data when switching dimensions.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> clearOnDisconnect = sgGeneral.add(new BoolSetting.Builder()
        .name("clear-on-disconnect")
        .description("Clears cached chunk data when leaving a world or server.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> renderHeight = sgRender.add(new IntSetting.Builder()
        .name("render-y")
        .description("Y-level at which chunk highlight planes are rendered.")
        .defaultValue(0)
        .sliderRange(-64, 320)
        .build()
    );

    private final Setting<Integer> renderDistance = sgRender.add(new IntSetting.Builder()
        .name("render-distance")
        .description("Maximum chunk distance from the player to render highlights.")
        .defaultValue(32)
        .min(4)
        .sliderRange(4, 64)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the chunk planes are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> newChunkSideColor = sgRender.add(new ColorSetting.Builder()
        .name("new-chunk-side")
        .description("Fill color for newly generated chunks.")
        .defaultValue(new SettingColor(255, 65, 65, 65))
        .build()
    );

    private final Setting<SettingColor> newChunkLineColor = sgRender.add(new ColorSetting.Builder()
        .name("new-chunk-line")
        .description("Outline color for newly generated chunks.")
        .defaultValue(new SettingColor(255, 65, 65, 200))
        .build()
    );

    private final Setting<SettingColor> oldChunkSideColor = sgRender.add(new ColorSetting.Builder()
        .name("old-chunk-side")
        .description("Fill color for older/previously generated chunks.")
        .defaultValue(new SettingColor(65, 230, 120, 45))
        .build()
    );

    private final Setting<SettingColor> oldChunkLineColor = sgRender.add(new ColorSetting.Builder()
        .name("old-chunk-line")
        .description("Outline color for older/previously generated chunks.")
        .defaultValue(new SettingColor(65, 230, 120, 180))
        .build()
    );

    private final Setting<Boolean> renderOldChunks = sgRender.add(new BoolSetting.Builder()
        .name("render-old-chunks")
        .description("Also render chunks classified as old.")
        .defaultValue(true)
        .build()
    );

    private final Set<ChunkPos> newChunks = Collections.synchronizedSet(new HashSet<>());
    private final Set<ChunkPos> oldChunks = Collections.synchronizedSet(new HashSet<>());
    private ResourceKey<Level> lastDimension;

    public NewerNewChunks() {
        super(Categories.World, "newer-new-chunks", "Highlights newly generated chunks vs older chunks using liquid and block heuristics.");
    }

    @Override
    public void onActivate() {
        if (mc.level != null) lastDimension = mc.level.dimension();
    }

    @Override
    public void onDeactivate() {
        newChunks.clear();
        oldChunks.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (clearOnDisconnect.get()) {
            newChunks.clear();
            oldChunks.clear();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null) return;
        if (clearOnDimensionChange.get() && lastDimension != null && !lastDimension.equals(mc.level.dimension())) {
            newChunks.clear();
            oldChunks.clear();
        }
        lastDimension = mc.level.dimension();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        LevelChunk chunk = event.chunk();
        if (chunk == null) return;
        analyzeChunk(chunk);
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (mc.level == null || !detectBlockUpdates.get()) return;

        if (event.packet instanceof ClientboundBlockUpdatePacket packet) {
            checkFluidUpdate(packet.getPos(), packet.getBlockState());
        } else if (event.packet instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates(this::checkFluidUpdate);
        } else if (event.packet instanceof ClientboundLevelChunkWithLightPacket packet) {
            ChunkPos pos = new ChunkPos(packet.getX(), packet.getZ());
            if (!newChunks.contains(pos) && !oldChunks.contains(pos)) {
                LevelChunk chunk = mc.level.getChunkSource().getChunkNow(packet.getX(), packet.getZ());
                if (chunk != null) analyzeChunk(chunk);
            }
        }
    }

    private void checkFluidUpdate(BlockPos pos, BlockState state) {
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty() && !fluid.isSource()) {
            ChunkPos chunkPos = new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
            for (Direction dir : HORIZONTAL_DIRS) {
                if (mc.level.getFluidState(pos.relative(dir)).isSource()) {
                    oldChunks.remove(chunkPos);
                    newChunks.add(chunkPos);
                    return;
                }
            }
        }
    }

    private void analyzeChunk(LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        if (newChunks.contains(pos)) return;

        boolean foundFlowingFluid = false;
        boolean foundModernBlock = false;

        LevelChunkSection[] sections = chunk.getSections();
        for (LevelChunkSection section : sections) {
            if (section == null || section.hasOnlyAir()) continue;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (detectLiquidFlow.get()) {
                            FluidState fluid = state.getFluidState();
                            if (!fluid.isEmpty() && !fluid.isSource()) {
                                foundFlowingFluid = true;
                            }
                        }
                        if (detectCopperAndDeepslate.get() && !foundModernBlock) {
                            if (state.is(Blocks.DEEPSLATE) || state.is(Blocks.COPPER_ORE)
                                || state.is(Blocks.DEEPSLATE_COPPER_ORE) || state.is(Blocks.TUFF)) {
                                foundModernBlock = true;
                            }
                        }
                        if (foundFlowingFluid && (!detectCopperAndDeepslate.get() || foundModernBlock)) {
                            oldChunks.remove(pos);
                            newChunks.add(pos);
                            return;
                        }
                    }
                }
            }
        }

        if (foundFlowingFluid || (detectCopperAndDeepslate.get() && foundModernBlock)) {
            oldChunks.remove(pos);
            newChunks.add(pos);
        } else {
            oldChunks.add(pos);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null) return;

        int playerChunkX = mc.player.chunkPosition().x();
        int playerChunkZ = mc.player.chunkPosition().z();
        int maxDist = renderDistance.get();
        double y = renderHeight.get();

        synchronized (newChunks) {
            for (ChunkPos pos : newChunks) {
                if (Math.abs(pos.x() - playerChunkX) > maxDist || Math.abs(pos.z() - playerChunkZ) > maxDist) continue;
                event.renderer.sideHorizontal(
                    pos.getMinBlockX(), y, pos.getMinBlockZ(),
                    pos.getMaxBlockX() + 1, pos.getMaxBlockZ() + 1,
                    newChunkSideColor.get(), newChunkLineColor.get(), shapeMode.get()
                );
            }
        }

        if (renderOldChunks.get()) {
            synchronized (oldChunks) {
                for (ChunkPos pos : oldChunks) {
                    if (Math.abs(pos.x() - playerChunkX) > maxDist || Math.abs(pos.z() - playerChunkZ) > maxDist) continue;
                    event.renderer.sideHorizontal(
                        pos.getMinBlockX(), y, pos.getMinBlockZ(),
                        pos.getMaxBlockX() + 1, pos.getMaxBlockZ() + 1,
                        oldChunkSideColor.get(), oldChunkLineColor.get(), shapeMode.get()
                    );
                }
            }
        }
    }

    @Override
    public String getInfoString() {
        return newChunks.size() + " new";
    }
}
