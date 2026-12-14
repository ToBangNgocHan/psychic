/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' EyeFinder.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import psychic.events.render.Render3DEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.combat.AntiBot;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class EyeFinder extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> maxRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("ray-range")
        .description("Maximum sightline raycast distance in blocks.")
        .defaultValue(8.0)
        .min(2.0)
        .sliderRange(2.0, 32.0)
        .build()
    );

    private final Setting<Double> playerDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("player-distance")
        .description("Maximum distance from you to render other players' sightlines.")
        .defaultValue(64.0)
        .min(8.0)
        .sliderRange(8.0, 128.0)
        .build()
    );

    private final Setting<Boolean> highlightBlock = sgRender.add(new BoolSetting.Builder()
        .name("highlight-block")
        .description("Highlights the block face each player is looking at.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the looked-at block face is rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(highlightBlock::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Sightline and outline color for enemies.")
        .defaultValue(new SettingColor(255, 85, 85, 220))
        .build()
    );

    private final Setting<SettingColor> friendColor = sgRender.add(new ColorSetting.Builder()
        .name("friend-color")
        .description("Sightline and outline color for friends.")
        .defaultValue(new SettingColor(75, 230, 130, 220))
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color for the highlighted block face.")
        .defaultValue(new SettingColor(255, 85, 85, 65))
        .visible(highlightBlock::get)
        .build()
    );

    public EyeFinder() {
        super(Categories.Render, "eye-finder", "Draws 3D sightlines from nearby players' eyes and highlights the block face they look at.");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;

        double maxPlayerDistSq = playerDistance.get() * playerDistance.get();
        double rayDist = maxRange.get();

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || AntiBot.isBot(player)) continue;
            if (player.distanceToSqr(mc.player) > maxPlayerDistSq) continue;

            HitResult hit = player.pick(rayDist, event.tickDelta, false);
            Vec3 eye = player.getEyePosition(event.tickDelta);
            Vec3 end = hit.getLocation();

            Color color = Friends.get().isFriend(player) ? friendColor.get() : lineColor.get();
            event.renderer.line(eye.x, eye.y, eye.z, end.x, end.y, end.z, color);

            if (highlightBlock.get() && hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                renderFace(event, bhr, color);
            }
        }
    }

    private void renderFace(Render3DEvent event, BlockHitResult bhr, Color outline) {
        BlockPos bp = bhr.getBlockPos();
        BlockState state = mc.level.getBlockState(bp);
        VoxelShape shape = state.getShape(mc.level, bp);
        if (shape.isEmpty()) return;

        AABB box = shape.bounds();
        Direction side = bhr.getDirection();

        if (side == Direction.UP || side == Direction.DOWN) {
            double y = bp.getY() + (side == Direction.DOWN ? box.minY : box.maxY);
            event.renderer.sideHorizontal(
                bp.getX() + box.minX, y, bp.getZ() + box.minZ,
                bp.getX() + box.maxX, bp.getZ() + box.maxZ,
                sideColor.get(), outline, shapeMode.get()
            );
        } else if (side == Direction.NORTH || side == Direction.SOUTH) {
            double z = bp.getZ() + (side == Direction.NORTH ? box.minZ : box.maxZ);
            event.renderer.sideVertical(
                bp.getX() + box.minX, bp.getY() + box.minY, z,
                bp.getX() + box.maxX, bp.getY() + box.maxY, z,
                sideColor.get(), outline, shapeMode.get()
            );
        } else {
            double x = bp.getX() + (side == Direction.WEST ? box.minX : box.maxX);
            event.renderer.sideVertical(
                x, bp.getY() + box.minY, bp.getZ() + box.minZ,
                x, bp.getY() + box.maxY, bp.getZ() + box.maxZ,
                sideColor.get(), outline, shapeMode.get()
            );
        }
    }
}
