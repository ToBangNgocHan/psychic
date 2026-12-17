/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render;

import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.mixin.MultiPlayerGameModeAccessor;
import psychic.renderer.Renderer2D;
import psychic.renderer.ShapeMode;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.PacketMine;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;

public class BreakIndicators extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<ShapeMode> shapeMode = sgGeneral.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the shapes are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<AnimMode> animMode = sgGeneral.add(new EnumSetting.Builder<AnimMode>()
        .name("animation")
        .description("RusherHack-style break animation mode (Grow expands outward, Shrink contracts inward, Static keeps full box).")
        .defaultValue(AnimMode.Grow)
        .build()
    );

    private final Setting<Boolean> ignoreSelf = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-self")
        .description("Skips rendering your own normal block breaking.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> showPercent = sgGeneral.add(new BoolSetting.Builder()
        .name("show-percent")
        .description("Renders a crisp 2D break-progress percentage label over mining blocks.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> packetMine = sgGeneral.add(new BoolSetting.Builder()
        .name("packet-mine")
        .description("Whether or not to render blocks being packet mined.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> startSideColor = sgGeneral.add(new ColorSetting.Builder()
        .name("start-side-color")
        .description("The side color for the non-broken block.")
        .defaultValue(new SettingColor(25, 252, 25, 150))
        .visible(() -> shapeMode.get().sides())
        .build()
    );

    private final Setting<SettingColor> startLineColor = sgGeneral.add(new ColorSetting.Builder()
        .name("start-line-color")
        .description("The line color for the non-broken block.")
        .defaultValue(new SettingColor(25, 252, 25, 150))
        .visible(() -> shapeMode.get().lines())
        .build()
    );

    private final Setting<SettingColor> endSideColor = sgGeneral.add(new ColorSetting.Builder()
        .name("end-side-color")
        .description("The side color for the fully-broken block.")
        .defaultValue(new SettingColor(255, 25, 25, 150))
        .visible(() -> shapeMode.get().sides())
        .build()
    );

    private final Setting<SettingColor> endLineColor = sgGeneral.add(new ColorSetting.Builder()
        .name("end-line-color")
        .description("The line color for the fully-broken block.")
        .defaultValue(new SettingColor(255, 25, 25, 150))
        .visible(() -> shapeMode.get().lines())
        .build()
    );

    private final Color cSides = new Color();
    private final Color cLines = new Color();
    private final List<BreakLabel> labels = new ArrayList<>();
    private final Vector3d pos3d = new Vector3d();
    private final Color labelBg = new Color(12, 14, 22, 165);

    public BreakIndicators() {
        super(Categories.Render, "break-esp", "Renders the progress of a block being broken.", "break-indicators");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        labels.clear();
        renderNormal(event);

        if (packetMine.get() && !Modules.get().get(PacketMine.class).blocks.isEmpty()) {
            renderPacket(event, Modules.get().get(PacketMine.class).blocks);
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!showPercent.get() || labels.isEmpty()) return;

        for (BreakLabel lbl : labels) {
            pos3d.set(lbl.pos.getX() + 0.5, lbl.pos.getY() + 0.5, lbl.pos.getZ() + 0.5);
            if (!NametagUtils.to2D(pos3d, 0.85, false)) continue;

            String text = Math.min(100, (int) Math.round(lbl.progress * 100.0)) + "%";
            NametagUtils.begin(pos3d, event.graphics);
            TextRenderer tr = TextRenderer.get();
            tr.begin(event.graphics, 1.0, false, true);

            double tw = tr.getWidth(text);
            double th = tr.getHeight();
            double pad = 2.5;
            Renderer2D.COLOR.begin();
            Renderer2D.COLOR.quad(-tw / 2.0 - pad, -th / 2.0 - pad, tw + pad * 2.0, th + pad * 2.0, labelBg);
            Renderer2D.COLOR.render();

            tr.render(text, -tw / 2.0, -th / 2.0, lbl.color, true);
            tr.end();
            NametagUtils.end(event.graphics);
        }
    }

    private void renderNormal(Render3DEvent event) {
        float ownBreakingStage = ((MultiPlayerGameModeAccessor) mc.gameMode).meteor$getBreakingProgress();
        BlockPos ownBreakingPos = ((MultiPlayerGameModeAccessor) mc.gameMode).meteor$getCurrentBreakingBlockPos();

        if (!ignoreSelf.get() && ownBreakingPos != null && ownBreakingStage > 0) {
            BlockState state = mc.level.getBlockState(ownBreakingPos);
            VoxelShape shape = state.getShape(mc.level, ownBreakingPos);
            if (shape == null || shape.isEmpty()) return;

            AABB orig = shape.bounds();

            double shrinkFactor = 1d - ownBreakingStage;

            renderBlock(event, orig, ownBreakingPos, shrinkFactor, ownBreakingStage);
        }

        for (SortedSet<BlockDestructionProgress> progresses : mc.level.destructionProgress().values()) {
            if (progresses.isEmpty()) continue;

            BlockDestructionProgress info = progresses.last();
            BlockPos pos = info.getPos();
            int stage = info.getProgress();
            if (pos.equals(ownBreakingPos)) continue;

            BlockState state = mc.level.getBlockState(pos);
            VoxelShape shape = state.getShape(mc.level, pos);
            if (shape == null || shape.isEmpty()) continue;

            AABB orig = shape.bounds();

            double shrinkFactor = (9 - (stage + 1)) / 9d;
            double progress = 1d - shrinkFactor;

            renderBlock(event, orig, pos, shrinkFactor, progress);
        }
    }

    private void renderPacket(Render3DEvent event, List<PacketMine.MyBlock> blocks) {
        for (PacketMine.MyBlock block : blocks) {
            if (block.mining && block.progress() != Double.POSITIVE_INFINITY) {
                VoxelShape shape = block.blockState.getShape(mc.level, block.blockPos);
                if (shape == null || shape.isEmpty()) return;

                AABB orig = shape.bounds();

                double progressNormalised = Math.min(1, block.progress());
                double shrinkFactor = 1d - progressNormalised;
                BlockPos pos = block.blockPos;

                renderBlock(event, orig, pos, shrinkFactor, progressNormalised);
            }
        }
    }

    private void renderBlock(Render3DEvent event, AABB orig, BlockPos pos, double shrinkFactor, double progress) {
        double effectiveShrink = switch (animMode.get()) {
            case Grow -> shrinkFactor;
            case Shrink -> progress;
            case Static -> 0.0;
        };

        AABB box = orig.contract(
            orig.getXsize() * effectiveShrink,
            orig.getYsize() * effectiveShrink,
            orig.getZsize() * effectiveShrink
        );

        double xShrink = (orig.getXsize() * effectiveShrink) / 2;
        double yShrink = (orig.getYsize() * effectiveShrink) / 2;
        double zShrink = (orig.getZsize() * effectiveShrink) / 2;

        double x1 = pos.getX() + box.minX + xShrink;
        double y1 = pos.getY() + box.minY + yShrink;
        double z1 = pos.getZ() + box.minZ + zShrink;
        double x2 = pos.getX() + box.maxX + xShrink;
        double y2 = pos.getY() + box.maxY + yShrink;
        double z2 = pos.getZ() + box.maxZ + zShrink;

        Color c1Sides = startSideColor.get().copy().a(startSideColor.get().a / 2);
        Color c2Sides = endSideColor.get().copy().a(endSideColor.get().a / 2);

        cSides.set(
            (int) Math.round(c1Sides.r + (c2Sides.r - c1Sides.r) * progress),
            (int) Math.round(c1Sides.g + (c2Sides.g - c1Sides.g) * progress),
            (int) Math.round(c1Sides.b + (c2Sides.b - c1Sides.b) * progress),
            (int) Math.round(c1Sides.a + (c2Sides.a - c1Sides.a) * progress)
        );

        Color c1Lines = startLineColor.get();
        Color c2Lines = endLineColor.get();

        cLines.set(
            (int) Math.round(c1Lines.r + (c2Lines.r - c1Lines.r) * progress),
            (int) Math.round(c1Lines.g + (c2Lines.g - c1Lines.g) * progress),
            (int) Math.round(c1Lines.b + (c2Lines.b - c1Lines.b) * progress),
            (int) Math.round(c1Lines.a + (c2Lines.a - c1Lines.a) * progress)
        );

        event.renderer.box(x1, y1, z1, x2, y2, z2, cSides, cLines, shapeMode.get(), 0);
        if (showPercent.get()) {
            labels.add(new BreakLabel(pos, progress, new Color(cLines)));
        }
    }

    private record BreakLabel(BlockPos pos, double progress, Color color) {
    }

    public enum AnimMode {
        Grow,
        Shrink,
        Static
    }
}
