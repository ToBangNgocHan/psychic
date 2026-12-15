/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's LegitHop speed mode.
 */

package psychic.systems.modules.movement.speed.modes;

import net.minecraft.world.phys.Vec3;
import psychic.systems.modules.movement.speed.SpeedMode;
import psychic.systems.modules.movement.speed.SpeedModes;
import psychic.utils.player.PlayerUtils;

public class LegitHop extends SpeedMode {
    private int airTicks;

    public LegitHop() {
        super(SpeedModes.LegitHop);
    }

    @Override
    protected void reset() {
        super.reset();
        airTicks = 0;
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;

        if (!PlayerUtils.isMoving()) {
            airTicks = 0;
            return;
        }

        if (mc.player.onGround()) {
            airTicks = 0;
            mc.player.setSprinting(true);
            mc.player.jumpFromGround();
        } else {
            airTicks++;
            // Subtle fast-fall after jump apex to accelerate ground re-contact (LiquidBounce LegitHop)
            if (settings.legitFastFall.get() && airTicks == 5) {
                Vec3 vel = mc.player.getDeltaMovement();
                if (vel.y < 0.0) {
                    mc.player.setDeltaMovement(vel.x, vel.y - 0.04, vel.z);
                }
            }
        }
    }
}
