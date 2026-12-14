/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' SkeletonESP.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import psychic.events.render.Render3DEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.combat.AntiBot;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class SkeletonESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<SettingColor> playerColor = sgGeneral.add(new ColorSetting.Builder()
        .name("player-color")
        .description("Skeleton color for regular players.")
        .defaultValue(new SettingColor(255, 255, 255, 235))
        .build()
    );

    private final Setting<SettingColor> friendColor = sgGeneral.add(new ColorSetting.Builder()
        .name("friend-color")
        .description("Skeleton color for friends.")
        .defaultValue(new SettingColor(75, 235, 130, 245))
        .build()
    );

    private final Setting<Double> maxDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-distance")
        .description("Maximum distance to render player skeletons.")
        .defaultValue(64.0)
        .min(8.0)
        .sliderRange(8.0, 128.0)
        .build()
    );

    private final Setting<Boolean> self = sgGeneral.add(new BoolSetting.Builder()
        .name("self")
        .description("Renders your own skeleton in third-person view.")
        .defaultValue(false)
        .build()
    );

    public SkeletonESP() {
        super(Categories.Render, "skeleton-esp", "Renders 3D articulated bone skeletons for nearby players.");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;

        double maxDistSq = maxDistance.get() * maxDistance.get();
        float pt = event.tickDelta;

        for (Player player : mc.level.players()) {
            if (!player.isAlive() || AntiBot.isBot(player)) continue;
            if (player == mc.player && (!self.get() || mc.options.getCameraType().isFirstPerson())) continue;
            if (player.distanceToSqr(mc.player) > maxDistSq) continue;

            Color color = Friends.get().isFriend(player) ? friendColor.get() : playerColor.get();
            renderSkeleton(event, player, pt, color);
        }
    }

    private void renderSkeleton(Render3DEvent event, Player p, float pt, Color color) {
        double x = Mth.lerp(pt, p.xo, p.getX());
        double y = Mth.lerp(pt, p.yo, p.getY());
        double z = Mth.lerp(pt, p.zo, p.getZ());

        boolean sneaking = p.isCrouching();
        double crouchOffset = sneaking ? 0.2 : 0.0;

        float bodyYawRad = (float) Math.toRadians(Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot));
        double rightX = Math.cos(bodyYawRad);
        double rightZ = Math.sin(bodyYawRad);
        double fwdX = -Math.sin(bodyYawRad);
        double fwdZ = Math.cos(bodyYawRad);

        // Key skeletal joints in world space
        Vec3 pelvis = new Vec3(x, y + 0.70 - crouchOffset, z);
        Vec3 chest = new Vec3(
            x + (sneaking ? fwdX * 0.14 : 0.0),
            y + 1.38 - crouchOffset,
            z + (sneaking ? fwdZ * 0.14 : 0.0)
        );
        Vec3 headTop = chest.add(0, 0.34, 0);

        double shoulderHalf = 0.28;
        Vec3 leftShoulder = chest.add(-rightX * shoulderHalf, 0, -rightZ * shoulderHalf);
        Vec3 rightShoulder = chest.add(rightX * shoulderHalf, 0, rightZ * shoulderHalf);

        double hipHalf = 0.13;
        Vec3 leftHip = pelvis.add(-rightX * hipHalf, 0, -rightZ * hipHalf);
        Vec3 rightHip = pelvis.add(rightX * hipHalf, 0, rightZ * hipHalf);

        // Limb swing animation
        float walkPos = p.walkAnimation.position(pt);
        float walkSpeed = Math.min(1.0f, p.walkAnimation.speed(pt));
        float limbAngle = Mth.cos(walkPos * 0.6662f) * 0.85f * walkSpeed;

        double armLen = 0.62;
        double legLen = 0.70 - crouchOffset;

        Vec3 leftHand = leftShoulder.add(
            fwdX * Math.sin(-limbAngle) * armLen,
            -Math.cos(-limbAngle) * armLen,
            fwdZ * Math.sin(-limbAngle) * armLen
        );
        Vec3 rightHand = rightShoulder.add(
            fwdX * Math.sin(limbAngle) * armLen,
            -Math.cos(limbAngle) * armLen,
            fwdZ * Math.sin(limbAngle) * armLen
        );

        Vec3 leftFoot = leftHip.add(
            fwdX * Math.sin(limbAngle) * legLen,
            -Math.cos(limbAngle) * legLen,
            fwdZ * Math.sin(limbAngle) * legLen
        );
        Vec3 rightFoot = rightHip.add(
            fwdX * Math.sin(-limbAngle) * legLen,
            -Math.cos(-limbAngle) * legLen,
            fwdZ * Math.sin(-limbAngle) * legLen
        );

        // Spine & head
        line(event, pelvis, chest, color);
        line(event, chest, headTop, color);
        // Shoulders & arms
        line(event, leftShoulder, rightShoulder, color);
        line(event, leftShoulder, leftHand, color);
        line(event, rightShoulder, rightHand, color);
        // Pelvis & legs
        line(event, leftHip, rightHip, color);
        line(event, leftHip, leftFoot, color);
        line(event, rightHip, rightFoot, color);
    }

    private void line(Render3DEvent event, Vec3 a, Vec3 b, Color color) {
        event.renderer.line(a.x, a.y, a.z, b.x, b.y, b.z, color);
    }
}
