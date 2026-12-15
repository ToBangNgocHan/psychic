/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's ModuleAntiFireball.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.Rotations;

public class AntiFireball extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Maximum distance to deflect incoming fireballs.")
        .defaultValue(4.5)
        .range(1.5, 6.5)
        .sliderRange(2.5, 6.0)
        .build()
    );

    private final Setting<Boolean> onlyIncoming = sgGeneral.add(new BoolSetting.Builder()
        .name("only-incoming")
        .description("Only deflects fireballs flying towards you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates toward the fireball before deflecting it.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> swing = sgGeneral.add(new BoolSetting.Builder()
        .name("swing")
        .description("Swings your hand when deflecting a fireball.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Ticks between deflections.")
        .defaultValue(3)
        .range(0, 15)
        .sliderRange(0, 10)
        .build()
    );

    private int cooldown;

    public AntiFireball() {
        super(Categories.Combat, "fireball", "Automatically deflects incoming fireballs (LiquidBounce style).", "anti-fireball");
    }

    @Override
    public void onActivate() {
        cooldown = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }

        LargeFireball closest = null;
        double closestDistSq = range.get() * range.get();
        Vec3 playerEye = mc.player.getEyePosition();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LargeFireball fireball) || !fireball.isAlive()) continue;

            double distSq = playerEye.distanceToSqr(fireball.position());
            if (distSq > closestDistSq) continue;

            if (onlyIncoming.get()) {
                Vec3 vel = fireball.getDeltaMovement();
                Vec3 toPlayer = playerEye.subtract(fireball.position());
                if (vel.lengthSqr() > 1e-4 && vel.dot(toPlayer) <= 0) continue;
            }

            closest = fireball;
            closestDistSq = distSq;
        }

        if (closest == null) return;

        final LargeFireball target = closest;
        Runnable hitAction = () -> {
            mc.gameMode.attack(mc.player, target);
            if (swing.get()) mc.player.swing(InteractionHand.MAIN_HAND);
            cooldown = cooldownTicks.get();
        };

        if (rotate.get()) {
            Rotations.rotate(Rotations.getYaw(target), Rotations.getPitch(target), 60, hitAction);
        } else {
            hitAction.run();
        }
    }
}
