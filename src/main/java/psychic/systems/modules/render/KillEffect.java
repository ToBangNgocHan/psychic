/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's KillEffect.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class KillEffect extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Visual effect spawned when an entity dies.")
        .defaultValue(Mode.Lightning)
        .build()
    );

    private final Setting<Boolean> includeMobs = sgGeneral.add(new BoolSetting.Builder()
        .name("mobs")
        .description("Also triggers on non-player living entities.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> playSound = sgGeneral.add(new BoolSetting.Builder()
        .name("play-sound")
        .description("Plays a client-side sound effect on kill.")
        .defaultValue(true)
        .build()
    );

    private final Map<UUID, Long> triggered = new HashMap<>();

    public KillEffect() {
        super(Categories.Render, "kill-effect", "Spawns visual effects when nearby players or mobs die.");
    }

    @Override
    public void onActivate() {
        triggered.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        triggered.entrySet().removeIf(e -> now - e.getValue() > 5000L);

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == mc.player) continue;
            if (!(entity instanceof LivingEntity living)) continue;
            if (!includeMobs.get() && !(entity instanceof Player)) continue;
            if (living.isAlive() && living.getHealth() > 0) continue;

            if (triggered.putIfAbsent(entity.getUUID(), now) == null) {
                spawnEffect(living);
            }
        }
    }

    private void spawnEffect(LivingEntity target) {
        switch (mode.get()) {
            case Lightning -> {
                LightningBolt bolt = new LightningBolt(EntityTypes.LIGHTNING_BOLT, mc.level);
                bolt.setPos(target.getX(), target.getY(), target.getZ());
                bolt.setVisualOnly(true);
                mc.level.addEntity(bolt);
                if (playSound.get()) {
                    mc.player.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.4f, 1.0f);
                }
            }
            case FlameBurst -> {
                for (int i = 0; i < 36; i++) {
                    double vx = (Math.random() - 0.5) * 0.4;
                    double vy = Math.random() * 0.4;
                    double vz = (Math.random() - 0.5) * 0.4;
                    mc.level.addParticle(ParticleTypes.FLAME, target.getX(), target.getY() + 1.0, target.getZ(), vx, vy, vz);
                }
                if (playSound.get()) {
                    mc.player.playSound(SoundEvents.FIREWORK_ROCKET_BLAST, 0.6f, 1.2f);
                }
            }
            case TotemPop -> {
                for (int i = 0; i < 40; i++) {
                    double vx = (Math.random() - 0.5) * 0.5;
                    double vy = Math.random() * 0.5;
                    double vz = (Math.random() - 0.5) * 0.5;
                    mc.level.addParticle(ParticleTypes.TOTEM_OF_UNDYING, target.getX(), target.getY() + 1.0, target.getZ(), vx, vy, vz);
                }
                if (playSound.get()) {
                    mc.player.playSound(SoundEvents.TOTEM_USE, 0.4f, 1.2f);
                }
            }
        }
    }

    public enum Mode {
        Lightning,
        FlameBurst,
        TotemPop
    }
}
