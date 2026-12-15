/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's TriggerBot.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class TriggerBot extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgCrit = settings.createGroup("Smart Crit");

    private final Setting<Set<EntityType<?>>> entities = sgGeneral.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Entities to attack when aimed at.")
        .onlyAttackable()
        .defaultValue(EntityTypes.PLAYER)
        .build()
    );

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Maximum attack distance.")
        .defaultValue(3.05)
        .min(1.0)
        .sliderMax(6.0)
        .build()
    );

    private final Setting<Boolean> onlyWhileClicking = sgGeneral.add(new BoolSetting.Builder()
        .name("only-while-clicking")
        .description("Only triggers while holding the attack button.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseInScreens = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-in-screens")
        .description("Does not attack while an inventory or screen is open.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> reactionDelayMs = sgGeneral.add(new IntSetting.Builder()
        .name("reaction-delay-ms")
        .description("Human reaction latency (ms) after crosshair first lands on a target before attacking.")
        .defaultValue(65)
        .range(0, 250)
        .sliderRange(0, 180)
        .build()
    );

    private final Setting<Integer> hitChance = sgGeneral.add(new IntSetting.Builder()
        .name("hit-chance")
        .description("Probability (%) of landing the attack instead of missing naturally.")
        .defaultValue(95)
        .range(1, 100)
        .sliderRange(50, 100)
        .build()
    );

    private final Setting<Double> cooldownThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("cooldown")
        .description("Minimum attack cooldown progress required before swinging.")
        .defaultValue(0.95)
        .range(0.0, 1.0)
        .sliderRange(0.5, 1.0)
        .build()
    );

    private final Setting<Boolean> pauseOnUse = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-on-use")
        .description("Does not attack while eating or using an item.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> minDelay = sgGeneral.add(new IntSetting.Builder()
        .name("min-random-delay")
        .description("Minimum extra random tick delay between attacks.")
        .defaultValue(0)
        .range(0, 20)
        .sliderRange(0, 10)
        .build()
    );

    private final Setting<Integer> maxDelay = sgGeneral.add(new IntSetting.Builder()
        .name("max-random-delay")
        .description("Maximum extra random tick delay between attacks.")
        .defaultValue(2)
        .range(0, 20)
        .sliderRange(0, 10)
        .build()
    );

    // Smart Crit

    private final Setting<Boolean> smartCrit = sgCrit.add(new BoolSetting.Builder()
        .name("smart-crit")
        .description("Waits until you are falling when jumping to land critical hits.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyCrits = sgCrit.add(new BoolSetting.Builder()
        .name("only-crits")
        .description("Only attacks when a critical hit is possible.")
        .defaultValue(false)
        .visible(smartCrit::get)
        .build()
    );

    private final Setting<Boolean> autoJump = sgCrit.add(new BoolSetting.Builder()
        .name("auto-jump")
        .description("Automatically jumps when aiming at a valid target on the ground.")
        .defaultValue(false)
        .visible(smartCrit::get)
        .build()
    );

    private int delayTicks;
    private int lastTargetId = -1;
    private long targetAcquiredAt;

    public TriggerBot() {
        super(Categories.Combat, "trigger", "Automatically attacks entities when your crosshair is over them.", "trigger-bot");
    }

    @Override
    public void onActivate() {
        delayTicks = 0;
        lastTargetId = -1;
        targetAcquiredAt = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (pauseInScreens.get() && mc.gui.screen() != null) return;
        if (onlyWhileClicking.get() && !mc.options.keyAttack.isDown()) {
            lastTargetId = -1;
            return;
        }
        if (pauseOnUse.get() && mc.player.isUsingItem()) return;

        if (!(mc.hitResult instanceof EntityHitResult hitResult)) {
            lastTargetId = -1;
            return;
        }
        Entity target = hitResult.getEntity();
        if (!isValidTarget(target)) {
            lastTargetId = -1;
            return;
        }

        long now = System.currentTimeMillis();
        if (target.getId() != lastTargetId) {
            lastTargetId = target.getId();
            int base = reactionDelayMs.get();
            long jitter = base > 0 ? ThreadLocalRandom.current().nextInt(base / 2 + 1) : 0;
            targetAcquiredAt = now + base + jitter;
        }

        if (now < targetAcquiredAt) return;

        if (smartCrit.get() && autoJump.get() && mc.player.onGround() && !mc.options.keyJump.isDown()) {
            mc.player.jumpFromGround();
        }

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        if (mc.player.getAttackStrengthScale(0.5f) < cooldownThreshold.get()) return;
        if (!canAttackCrit()) return;

        if (hitChance.get() >= 100 || ThreadLocalRandom.current().nextInt(100) < hitChance.get()) {
            mc.gameMode.attack(mc.player, target);
        }
        mc.player.swing(InteractionHand.MAIN_HAND);

        int min = Math.min(minDelay.get(), maxDelay.get());
        int max = Math.max(minDelay.get(), maxDelay.get());
        delayTicks = max > min ? ThreadLocalRandom.current().nextInt(min, max + 1) : min;
    }

    private boolean isValidTarget(Entity entity) {
        if (entity == null || entity == mc.player) return false;
        if (!entities.get().contains(entity.getType())) return false;
        if (entity instanceof LivingEntity living && (living.isDeadOrDying() || living.getHealth() <= 0)) return false;
        if (entity instanceof Player player) {
            if (!Friends.get().shouldAttack(player)) return false;
            if (Teams.isTeammate(player)) return false;
            if (AntiBot.isBot(player)) return false;
        }
        return mc.player.distanceTo(entity) <= range.get();
    }

    private boolean canAttackCrit() {
        if (!smartCrit.get()) return true;

        boolean skipCrit = mc.player.getAbilities().flying
            || mc.player.isFallFlying()
            || mc.player.hasEffect(MobEffects.BLINDNESS)
            || mc.player.onClimbable()
            || mc.player.isInLava()
            || mc.player.isInWater()
            || mc.level.getBlockState(mc.player.blockPosition()).is(Blocks.COBWEB);

        if (skipCrit) return true;

        if (!onlyCrits.get() && !autoJump.get() && !mc.options.keyJump.isDown() && mc.player.onGround()) {
            return true;
        }

        return !mc.player.onGround() && mc.player.fallDistance > 0.0f;
    }
}
