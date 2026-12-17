/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's NewChunks module.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import psychic.events.game.GameLeftEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.BlockUpdateEvent;
import psychic.events.world.ChunkDataEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.Dimension;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class NewChunks extends Module {
    private static final Direction[] FLOW_DIRS = {Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH, Direction.UP};

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> detectFlowing = sgGeneral.add(new BoolSetting.Builder()
        .name("flowing-liquids")
        .description("Marks chunks containing active flowing water/lava as newly generated.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> detectLiveFlow = sgGeneral.add(new BoolSetting.Builder()
        .name("live-liquid-updates")
        .description("Marks chunks when a liquid update spreads after chunk load.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> inverse = sgGeneral.add(new BoolSetting.Builder()
        .name("inverse")
        .description("Highlights older chunks instead of newly generated chunks.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> renderDistance = sgGeneral.add(new IntSetting.Builder()
        .name("render-distance")
        .description("Maximum chunk distance to render overlays.")
        .defaultValue(14)
        .range(4, 32)
        .sliderRange(6, 24)
        .build()
    );

    private final Setting<Boolean> alertSound = sgGeneral.add(new BoolSetting.Builder()
        .name("alert-sound")
        .description("Plays a subtle chime when a new chunk is first detected.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> renderY = sgRender.add(new IntSetting.Builder()
        .name("y-level")
        .description("Y coordinate at which to render the chunk overlay plane.")
        .defaultValue(0)
        .range(-64, 320)
        .sliderRange(-64, 128)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How detected chunks are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> overworldColor = sgRender.add(new ColorSetting.Builder()
        .name("overworld-color")
        .description("Highlight color in the Overworld.")
        .defaultValue(new SettingColor(255, 65, 85, 95))
        .build()
    );

    private final Setting<SettingColor> netherColor = sgRender.add(new ColorSetting.Builder()
        .name("nether-color")
        .description("Highlight color in the Nether.")
        .defaultValue(new SettingColor(255, 165, 45, 95))
        .build()
    );

    private final Setting<SettingColor> endColor = sgRender.add(new ColorSetting.Builder()
        .name("end-color")
        .description("Highlight color in the End.")
        .defaultValue(new SettingColor(185, 90, 255, 95))
        .build()
    );

    private final Set<ChunkPos> newChunks = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<ChunkPos> oldChunks = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Color outlineColor = new Color();

    public NewChunks() {
        super(Categories.Render, "new-chunks", "Highlights newly generated chunks using liquid flow heuristics for base and highway hunting.", "chunk-finder");
    }

    @Override
    public void onDeactivate() {
        newChunks.clear();
        oldChunks.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        newChunks.clear();
        oldChunks.clear();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (!detectFlowing.get() || mc.level == null) return;
        LevelChunk chunk = event.chunk();
        ChunkPos pos = chunk.getPos();

        if (newChunks.contains(pos)) return;

        boolean hasFlowing = false;
        LevelChunkSection[] sections = chunk.getSections();
        int minY = chunk.getMinY();

        outer:
        for (int sIdx = 0; sIdx < sections.length; sIdx++) {
            LevelChunkSection section = sections[sIdx];
            if (section == null || section.hasOnlyAir()) continue;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        FluidState fluid = section.getFluidState(x, y, z);
                        if (!fluid.isEmpty() && !fluid.isSource()) {
                            hasFlowing = true;
                            break outer;
                        }
                    }
                }
            }
        }

        if (hasFlowing) {
            markNew(pos);
        } else if (!oldChunks.contains(pos) && minY <= 0) {
            oldChunks.add(pos);
        }
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        if (!detectLiveFlow.get() || mc.level == null) return;
        FluidState fluid = event.newState.getFluidState();
        if (fluid.isEmpty() || fluid.isSource()) return;

        BlockPos pos = event.pos;
        for (Direction dir : FLOW_DIRS) {
            if (!mc.level.getFluidState(pos.relative(dir)).isEmpty()) {
                markNew(ChunkPos.containing(pos));
                return;
            }
        }
    }

    private void markNew(ChunkPos pos) {
        oldChunks.remove(pos);
        if (newChunks.add(pos) && alertSound.get() && mc.player != null && mc.level != null) {
            mc.level.playSound(mc.player, mc.player, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.AMBIENT, 0.35f, 1.4f);
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) return;

        Set<ChunkPos> source = inverse.get() ? oldChunks : newChunks;
        if (source.isEmpty()) return;

        Color fill = getDimensionColor();
        outlineColor.set(fill.r, fill.g, fill.b, Math.min(255, fill.a + 110));

        ChunkPos playerChunk = mc.player.chunkPosition();
        int maxDist = renderDistance.get();
        double y = renderY.get();
        ShapeMode mode = shapeMode.get();

        for (ChunkPos pos : source) {
            if (Math.abs(pos.x() - playerChunk.x()) > maxDist || Math.abs(pos.z() - playerChunk.z()) > maxDist) {
                continue;
            }
            double x1 = pos.getMinBlockX();
            double z1 = pos.getMinBlockZ();
            double x2 = x1 + 16.0;
            double z2 = z1 + 16.0;

            event.renderer.box(x1, y, z1, x2, y + 0.02, z2, fill, outlineColor, mode, 0);
        }
    }

    private Color getDimensionColor() {
        Dimension dim = PlayerUtils.getDimension();
        return switch (dim) {
            case Nether -> netherColor.get();
            case End -> endColor.get();
            default -> overworldColor.get();
        };
    }

    @Override
    public String getInfoString() {
        return String.valueOf(newChunks.size());
    }
}
