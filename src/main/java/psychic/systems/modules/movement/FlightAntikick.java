/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's FlightAntikick.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class FlightAntikick extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("Ticks between downward anti-kick pulses while airborne.")
        .defaultValue(30)
        .min(5)
        .sliderRange(5, 75)
        .build()
    );

    private final Setting<Double> dropAmount = sgGeneral.add(new DoubleSetting.Builder()
        .name("drop-amount")
        .description("Downward Y velocity applied during each pulse.")
        .defaultValue(0.04)
        .min(0.01)
        .sliderRange(0.01, 0.2)
        .build()
    );

    private int airborneTicks;

    public FlightAntikick() {
        super(Categories.Movement, "flight-antikick", "Applies subtle periodic downward pulses while hovering in mid-air.");
    }

    @Override
    public void onActivate() {
        airborneTicks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        if (mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava() || mc.player.onClimbable()) {
            airborneTicks = 0;
            return;
        }

        if (++airborneTicks >= delay.get()) {
            airborneTicks = 0;
            Vec3 vel = mc.player.getDeltaMovement();
            if (vel.y > -dropAmount.get()) {
                mc.player.setDeltaMovement(vel.x, -dropAmount.get(), vel.z);
            }
        }
    }
}
