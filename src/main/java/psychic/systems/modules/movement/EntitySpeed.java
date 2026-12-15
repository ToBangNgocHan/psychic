/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's EntitySpeed.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.PlayerUtils;

public class EntitySpeed extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Horizontal speed in blocks per second while riding an entity.")
        .defaultValue(12.0)
        .min(1.0)
        .sliderRange(2.0, 40.0)
        .build()
    );

    private final Setting<Boolean> onlyLiving = sgGeneral.add(new BoolSetting.Builder()
        .name("only-living")
        .description("Only applies to living mounts (horses, donkeys, pigs, striders) and ignores boats.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-ground")
        .description("Only boosts speed when the mount is on the ground.")
        .defaultValue(false)
        .build()
    );

    public EntitySpeed() {
        super(Categories.Movement, "mount", "Controls horizontal movement speed while riding entities.", "entity-speed");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || !mc.player.isPassenger()) return;
        Entity vehicle = mc.player.getVehicle();
        if (vehicle == null) return;
        if (onlyLiving.get() && !(vehicle instanceof LivingEntity)) return;
        if (onlyOnGround.get() && !vehicle.onGround()) return;

        Vec3 horizontal = PlayerUtils.getHorizontalVelocity(speed.get());
        vehicle.setDeltaMovement(horizontal.x, vehicle.getDeltaMovement().y, horizontal.z);
    }
}
