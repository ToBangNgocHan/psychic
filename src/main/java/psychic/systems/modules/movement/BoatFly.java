/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's BoatFly.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.PlayerUtils;

public class BoatFly extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Horizontal flight speed in blocks per second.")
        .defaultValue(15.0)
        .min(1.0)
        .sliderRange(1.0, 50.0)
        .build()
    );

    private final Setting<Double> verticalSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("vertical-speed")
        .description("Vertical climb/descend speed in blocks per tick.")
        .defaultValue(0.4)
        .min(0.05)
        .sliderRange(0.1, 2.0)
        .build()
    );

    private final Setting<Double> fallSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("fall-speed")
        .description("Gentle downward drift speed to reduce anti-cheat fly kicks.")
        .defaultValue(0.04)
        .min(0.0)
        .sliderRange(0.0, 0.2)
        .build()
    );

    private final Setting<Boolean> matchYaw = sgGeneral.add(new BoolSetting.Builder()
        .name("match-yaw")
        .description("Aligns the vehicle's yaw with your camera yaw.")
        .defaultValue(true)
        .build()
    );

    public BoatFly() {
        super(Categories.Movement, "boat-fly", "Allows you to fly while riding boats and other vehicles.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || !mc.player.isPassenger()) return;
        Entity vehicle = mc.player.getVehicle();
        if (vehicle == null) return;

        if (matchYaw.get()) {
            vehicle.setYRot(mc.player.getYRot());
        }

        Vec3 horizontal = PlayerUtils.getHorizontalVelocity(speed.get());
        double vy = -fallSpeed.get();
        if (mc.options.keyJump.isDown()) {
            vy = verticalSpeed.get();
        } else if (mc.options.keySprint.isDown()) {
            vy = -verticalSpeed.get();
        }

        vehicle.setDeltaMovement(horizontal.x, vy, horizontal.z);
    }
}
