/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's SpeedGrimCollide.
 */

package psychic.systems.modules.movement.speed.modes;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import psychic.systems.modules.movement.speed.SpeedMode;
import psychic.systems.modules.movement.speed.SpeedModes;
import psychic.utils.player.PlayerUtils;

public class GrimCollide extends SpeedMode {
    public GrimCollide() {
        super(SpeedModes.GrimCollide);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null || !PlayerUtils.isMoving()) return;

        AABB expanded = mc.player.getBoundingBox().inflate(settings.grimExpand.get());
        int collisions = 0;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == mc.player || !entity.isAlive()) continue;
            if (!(entity instanceof LivingEntity) || entity instanceof ArmorStand) continue;
            if (expanded.intersects(entity.getBoundingBox())) {
                collisions++;
            }
        }

        if (collisions > 0) {
            double boost = settings.grimBoost.get() * Math.min(collisions, 3);
            double rad = Math.toRadians(getMoveYaw());
            Vec3 vel = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(
                vel.x + (-Math.sin(rad) * boost),
                vel.y,
                vel.z + (Math.cos(rad) * boost)
            );
        }
    }

    private float getMoveYaw() {
        float forward = Math.signum(mc.player.input.getMoveVector().y);
        float side = Math.signum(mc.player.input.getMoveVector().x);
        float yaw = mc.player.getYRot();

        if (forward == 0f && side == 0f) return yaw;
        float strafe = 90f * side;
        if (forward != 0f) strafe *= forward * 0.5f;
        yaw -= strafe;
        if (forward < 0f) yaw -= 180f;
        return yaw;
    }
}
