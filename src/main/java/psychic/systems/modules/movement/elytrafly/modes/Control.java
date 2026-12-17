/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's ElytraFly Control mode (Aim, Jump, GlideSpeed, Off ascend modes
 * with smooth acceleration curve and zero idle drift).
 */

package psychic.systems.modules.movement.elytrafly.modes;

import net.minecraft.world.phys.Vec3;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.systems.modules.movement.elytrafly.ElytraFlightMode;
import psychic.systems.modules.movement.elytrafly.ElytraFlightModes;
import psychic.systems.modules.movement.elytrafly.ElytraFly;
import psychic.utils.player.PlayerUtils;

public class Control extends ElytraFlightMode {
    public Control() {
        super(ElytraFlightModes.Control);
    }

    @Override
    public void handleFallMultiplier() {
        ElytraFly.AscendMode ascend = elytraFly.controlAscend.get();
        if (ascend == ElytraFly.AscendMode.GlideSpeed) {
            if (velY < 0) velY *= elytraFly.fallMultiplier.get();
            else velY = 0;
        } else {
            velY = -Math.abs(elytraFly.fallMultiplier.get()) * 0.01;
        }
    }

    @Override
    public void handleHorizontalSpeed(PlayerMoveEvent event) {
        ElytraFly.AscendMode ascend = elytraFly.controlAscend.get();

        if (ascend == ElytraFly.AscendMode.Aim && mc.options.keyUp.isDown()) {
            Vec3 look = Vec3.directionFromRotation(mc.player.getXRot(), mc.player.getYRot());
            double speed = getSpeed();
            velX = look.x * speed;
            velY = look.y * speed;
            velZ = look.z * speed;

            if (mc.options.keyRight.isDown()) {
                velX += right.x * speed * 6.0;
                velZ += right.z * speed * 6.0;
            } else if (mc.options.keyLeft.isDown()) {
                velX -= right.x * speed * 6.0;
                velZ -= right.z * speed * 6.0;
            }
            return;
        }

        super.handleHorizontalSpeed(event);
    }

    @Override
    public void handleVerticalSpeed(PlayerMoveEvent event) {
        ElytraFly.AscendMode ascend = elytraFly.controlAscend.get();

        switch (ascend) {
            case Jump -> {
                if (mc.options.keyJump.isDown()) velY = 0.5 * elytraFly.verticalSpeed.get();
                else if (mc.options.keyShift.isDown()) velY = -0.5 * elytraFly.verticalSpeed.get();
                else velY = -0.0001;
            }
            case Aim -> {
                if (!mc.options.keyUp.isDown()) {
                    if (mc.options.keyJump.isDown()) velY = 0.5 * elytraFly.verticalSpeed.get();
                    else if (mc.options.keyShift.isDown()) velY = -0.5 * elytraFly.verticalSpeed.get();
                    else velY = -0.0001;
                }
            }
            case GlideSpeed -> {
                if (mc.options.keyJump.isDown()) velY += 0.35 * elytraFly.verticalSpeed.get();
                else if (mc.options.keyShift.isDown()) velY -= 0.5 * elytraFly.verticalSpeed.get();
            }
            case Off -> {
                if (mc.options.keyShift.isDown()) velY = -0.5 * elytraFly.verticalSpeed.get();
                else velY = -0.0001;
            }
        }
    }

    @Override
    public void handleAcceleration() {
        if (elytraFly.acceleration.get()) {
            if (!PlayerUtils.isMoving()) {
                acceleration = 0;
            } else {
                acceleration = Math.min(
                    Math.max(acceleration, elytraFly.accelerationMin.get()) + elytraFly.accelerationStep.get() * 0.08,
                    elytraFly.horizontalSpeed.get()
                );
            }
        } else {
            acceleration = elytraFly.horizontalSpeed.get();
        }
    }
}
