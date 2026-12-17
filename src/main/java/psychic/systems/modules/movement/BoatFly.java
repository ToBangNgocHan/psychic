/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Upgraded with Anubis Client's VehicleAntiKick and BoatNoclip mechanics (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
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

    private final Setting<Boolean> antiKick = sgGeneral.add(new BoolSetting.Builder()
        .name("vehicle-anti-kick")
        .description("Anubis-style VehicleAntiKick: periodically applies a micro-drop so servers do not kick for vehicle flight.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> antiKickInterval = sgGeneral.add(new IntSetting.Builder()
        .name("anti-kick-interval")
        .description("Ticks between downward anti-kick pulses.")
        .defaultValue(28)
        .range(10, 80)
        .sliderRange(15, 50)
        .visible(antiKick::get)
        .build()
    );

    private final Setting<Boolean> noclip = sgGeneral.add(new BoolSetting.Builder()
        .name("noclip")
        .description("Anubis-style BoatNoclip: disables vehicle block collision while riding.")
        .defaultValue(false)
        .build()
    );

    private int antiKickTicks;
    private Entity noclippedVehicle;

    public BoatFly() {
        super(Categories.Movement, "boat-fly", "Allows you to fly while riding boats and vehicles with anti-kick and optional noclip.");
    }

    @Override
    public void onActivate() {
        antiKickTicks = 0;
        noclippedVehicle = null;
    }

    @Override
    public void onDeactivate() {
        clearNoclip();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || !mc.player.isPassenger()) {
            clearNoclip();
            antiKickTicks = 0;
            return;
        }
        Entity vehicle = mc.player.getVehicle();
        if (vehicle == null) {
            clearNoclip();
            return;
        }

        if (noclip.get()) {
            if (noclippedVehicle != null && noclippedVehicle != vehicle) {
                noclippedVehicle.noPhysics = false;
            }
            vehicle.noPhysics = true;
            noclippedVehicle = vehicle;
        } else {
            clearNoclip();
        }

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

        if (antiKick.get() && !vehicle.onGround()) {
            if (++antiKickTicks >= antiKickInterval.get()) {
                antiKickTicks = 0;
                vy = Math.min(vy, -0.045);
            }
        } else {
            antiKickTicks = 0;
        }

        vehicle.setDeltaMovement(horizontal.x, vy, horizontal.z);
    }

    private void clearNoclip() {
        if (noclippedVehicle != null) {
            noclippedVehicle.noPhysics = false;
            noclippedVehicle = null;
        }
    }
}
