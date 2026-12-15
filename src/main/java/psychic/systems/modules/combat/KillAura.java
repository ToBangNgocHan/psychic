/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.combat;

import psychic.events.packets.PacketEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.entity.EntityAgeTest;
import psychic.utils.entity.EntityUtils;
import psychic.utils.entity.SortPriority;
import psychic.utils.entity.Target;
import psychic.utils.entity.TargetUtils;
import psychic.utils.entity.fakeplayer.FakePlayerEntity;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.player.Rotations;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class KillAura extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTargeting = settings.createGroup("Targeting");
    private final SettingGroup sgTiming = settings.createGroup("Timing");
    private final SettingGroup sgRender = settings.createGroup("Render");

    // General

    private final Setting<AttackItems> attackWhenHolding = sgGeneral.add(new EnumSetting.Builder<AttackItems>()
        .name("attack-when-holding")
        .description("Only attacks an entity when a specified item is in your hand.")
        .defaultValue(AttackItems.Weapons)
        .build()
    );

    private final Setting<List<Item>> weapons = sgGeneral.add(new ItemListSetting.Builder()
        .name("selected-weapon-types")
        .description("Which types of weapons to attack with (if you select the diamond sword, any type of sword may be used to attack).")
        .defaultValue(Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.TRIDENT)
        .filter(FILTER::contains)
        .visible(() -> attackWhenHolding.get() == AttackItems.Weapons)
        .build()
    );

    private final Setting<RotationMode> rotation = sgGeneral.add(new EnumSetting.Builder<RotationMode>()
        .name("rotate")
        .description("Determines when you should rotate towards the target.")
        .defaultValue(RotationMode.Always)
        .build()
    );

    private final Setting<Boolean> smartAim = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-aim")
        .description("Aims at the closest point on the target's hitbox instead of its center.")
        .defaultValue(true)
        .visible(() -> rotation.get() != RotationMode.None)
        .build()
    );

    private final Setting<Double> aimJitter = sgGeneral.add(new DoubleSetting.Builder()
        .name("aim-jitter")
        .description("Subtle randomized aim offset in degrees (quantized by GCD fix) for legit-looking rotations.")
        .defaultValue(0.35)
        .range(0.0, 3.0)
        .sliderRange(0.0, 2.5)
        .visible(() -> rotation.get() != RotationMode.None)
        .build()
    );

    private final Setting<Boolean> raycast = sgGeneral.add(new BoolSetting.Builder()
        .name("raycast")
        .description("Only attacks when your server rotation ray intersects the target's hitbox (LiquidBounce style).")
        .defaultValue(true)
        .visible(() -> rotation.get() != RotationMode.None)
        .build()
    );

    private final Setting<HitSelectMode> hitSelect = sgGeneral.add(new EnumSetting.Builder<HitSelectMode>()
        .name("hit-select")
        .description("Delays hits strategically to win trades and reduce knockback (LiquidBounce / PvP HitSelect).")
        .defaultValue(HitSelectMode.Off)
        .build()
    );

    private final Setting<Integer> hitSelectHurtTime = sgGeneral.add(new IntSetting.Builder()
        .name("hit-select-hurt-time")
        .description("Maximum target hurtTime allowed when HitSelect Pause is active.")
        .defaultValue(2)
        .range(0, 9)
        .sliderRange(0, 9)
        .visible(() -> hitSelect.get() == HitSelectMode.Pause)
        .build()
    );

    private final Setting<Boolean> failSwing = sgGeneral.add(new BoolSetting.Builder()
        .name("fail-swing")
        .description("Swings naturally when a target is just outside attack range to mimic legit clicking.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> failSwingRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("fail-swing-range")
        .description("Maximum distance for fail-swings.")
        .defaultValue(5.5)
        .min(3.0)
        .sliderMax(8.0)
        .visible(failSwing::get)
        .build()
    );

    private final Setting<Boolean> smartCrit = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-crit")
        .description("Waits until falling while airborne to land critical hits.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> sprintReset = sgGeneral.add(new BoolSetting.Builder()
        .name("sprint-reset")
        .description("Temporarily stops sprinting via packets before hitting so critical hits register.")
        .defaultValue(false)
        .build()
    );

    // Render

    private final Setting<Boolean> renderTarget = sgRender.add(new BoolSetting.Builder()
        .name("target-esp")
        .description("Renders an animated ThunderHack-style ring around your active target.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> targetEspColor = sgRender.add(new ColorSetting.Builder()
        .name("esp-color")
        .description("Color of the animated target ring.")
        .defaultValue(new SettingColor(140, 100, 255, 220))
        .visible(renderTarget::get)
        .build()
    );

    private final Setting<Boolean> autoSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-switch")
        .description("Switches to an acceptable weapon when attacking the target.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Switches to your previous slot when done attacking the target.")
        .defaultValue(false)
        .visible(autoSwitch::get)
        .build()
    );

    private final Setting<ShieldMode> shieldMode = sgGeneral.add(new EnumSetting.Builder<ShieldMode>()
        .name("shield-mode")
        .description("""
                What to do when your target is blocking with a shield:
                - Ignore:   Don't attack them if they are blocking
                - Break:    Swap to an axe to disable the shield (Only if Auto Switch is enabled)
                - None:     Attack them as normal
            """)
        .defaultValue(ShieldMode.None)
        .build()
    );

    private final Setting<Boolean> onlyOnClick = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-click")
        .description("Only attacks when holding left click.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> onlyOnLook = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-look")
        .description("Only attacks when looking at an entity.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> pauseInScreens = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-in-screens")
        .description("Does not attack while an inventory, chest, or chat screen is open.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> hitChance = sgGeneral.add(new IntSetting.Builder()
        .name("hit-chance")
        .description("Probability (%) of landing a hit vs swinging naturally (humanized miss rate).")
        .defaultValue(95)
        .range(1, 100)
        .sliderRange(50, 100)
        .build()
    );

    // Targeting

    private final Setting<Set<EntityType<?>>> entities = sgTargeting.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Entities to attack.")
        .onlyAttackable()
        .defaultValue(EntityTypes.PLAYER)
        .build()
    );

    private final Setting<SortPriority> priority = sgTargeting.add(new EnumSetting.Builder<SortPriority>()
        .name("priority")
        .description("How to filter targets within range.")
        .defaultValue(SortPriority.ClosestAngle)
        .build()
    );

    private final Setting<Integer> maxTargets = sgTargeting.add(new IntSetting.Builder()
        .name("max-targets")
        .description("How many entities to target at once.")
        .defaultValue(1)
        .min(1)
        .sliderRange(1, 5)
        .visible(() -> !onlyOnLook.get())
        .build()
    );

    private final Setting<Double> range = sgTargeting.add(new DoubleSetting.Builder()
        .name("range")
        .description("The maximum range the entity can be to attack it.")
        .defaultValue(3.1)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<Double> wallsRange = sgTargeting.add(new DoubleSetting.Builder()
        .name("walls-range")
        .description("The maximum range the entity can be attacked through walls.")
        .defaultValue(0.0)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<Double> fov = sgTargeting.add(new DoubleSetting.Builder()
        .name("fov")
        .description("Horizontal view cone in degrees within which targets are engaged (360 = all around).")
        .defaultValue(160.0)
        .range(15.0, 360.0)
        .sliderRange(30.0, 360.0)
        .build()
    );

    private final Setting<EntityAgeTest> passiveMobAgeFilter = sgTargeting.add(new EnumSetting.Builder<EntityAgeTest>()
        .name("passive-mob-age-filter")
        .description("Determines the age of passive mobs to target (animals, villagers).")
        .defaultValue(EntityAgeTest.Adult)
        .build()
    );

    private final Setting<EntityAgeTest> hostileMobAgeFilter = sgTargeting.add(new EnumSetting.Builder<EntityAgeTest>()
        .name("hostile-mob-age-filter")
        .description("Determines the age of hostile mobs to target (zombies, piglins, hoglins, zoglins).")
        .defaultValue(EntityAgeTest.Both)
        .build()
    );

    private final Setting<Boolean> ignoreNamed = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-named")
        .description("Whether or not to attack mobs with a name.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> ignorePassive = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-passive")
        .description("Will only attack sometimes passive mobs if they are targeting you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreTamed = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-tamed")
        .description("Will avoid attacking mobs you tamed.")
        .defaultValue(false)
        .build()
    );

    // Timing

    private final Setting<Boolean> pauseOnLag = sgTiming.add(new BoolSetting.Builder()
        .name("pause-on-lag")
        .description("Pauses if the server is lagging.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseOnUse = sgTiming.add(new BoolSetting.Builder()
        .name("pause-on-use")
        .description("Does not attack while using an item.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> pauseOnCA = sgTiming.add(new BoolSetting.Builder()
        .name("pause-on-CA")
        .description("Does not attack while CA is placing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> tpsSync = sgTiming.add(new BoolSetting.Builder()
        .name("TPS-sync")
        .description("Tries to sync attack delay with the server's TPS.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> customDelay = sgTiming.add(new BoolSetting.Builder()
        .name("custom-delay")
        .description("Use a custom delay instead of the vanilla cooldown.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> hitDelay = sgTiming.add(new IntSetting.Builder()
        .name("hit-delay")
        .description("How fast you hit the entity in ticks.")
        .defaultValue(11)
        .min(0)
        .sliderMax(60)
        .visible(customDelay::get)
        .build()
    );

    private final Setting<Integer> switchDelay = sgTiming.add(new IntSetting.Builder()
        .name("switch-delay")
        .description("How many ticks to wait before hitting an entity after switching hotbar slots.")
        .defaultValue(0)
        .min(0)
        .sliderMax(10)
        .build()
    );

    private final Setting<Integer> delayJitter = sgTiming.add(new IntSetting.Builder()
        .name("delay-jitter")
        .description("Extra randomized tick variance (0..N) added between attacks for human-like timing.")
        .defaultValue(1)
        .range(0, 6)
        .sliderRange(0, 5)
        .build()
    );

    private final static Set<Item> FILTER = Set.of(Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.DIAMOND_PICKAXE, Items.DIAMOND_SHOVEL, Items.DIAMOND_HOE, Items.MACE, Items.DIAMOND_SPEAR, Items.TRIDENT);
    private final List<Entity> targets = new ArrayList<>();
    private int switchTimer, hitTimer, jitterTimer;
    public boolean attacking, swapped;
    public static int previousSlot;

    public KillAura() {
        super(Categories.Combat, "aura", "Attacks specified entities around you.", "kill-aura");
    }

    @Override
    public void onActivate() {
        previousSlot = -1;
        swapped = false;
    }

    @Override
    public void onDeactivate() {
        targets.clear();
        stopAttacking();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!mc.player.isAlive() || PlayerUtils.getGameMode() == GameType.SPECTATOR) {
            stopAttacking();
            return;
        }
        if (pauseInScreens.get() && mc.gui.screen() != null) {
            stopAttacking();
            return;
        }
        if (pauseOnUse.get() && (mc.gameMode.isDestroying() || mc.player.isUsingItem())) {
            stopAttacking();
            return;
        }
        if (onlyOnClick.get() && !mc.options.keyAttack.isDown()) {
            stopAttacking();
            return;
        }
        if (TickRate.INSTANCE.getTimeSinceLastTick() >= 1f && pauseOnLag.get()) {
            stopAttacking();
            return;
        }
        if (pauseOnCA.get() && Modules.get().get(CrystalAura.class).isActive() && Modules.get().get(CrystalAura.class).kaTimer > 0) {
            stopAttacking();
            return;
        }
        if (onlyOnLook.get()) {
            Entity targeted = mc.crosshairPickEntity;

            if (targeted == null || !entityCheck(targeted)) {
                stopAttacking();
                return;
            }

            targets.clear();
            targets.add(mc.crosshairPickEntity);
        } else {
            targets.clear();
            TargetUtils.getList(targets, this::entityCheck, priority.get(), maxTargets.get());
        }

        if (targets.isEmpty()) {
            stopAttacking();
            tryFailSwing();
            return;
        }

        Entity primary = targets.getFirst();

        if (autoSwitch.get()) {
            FindItemResult weaponResult = new FindItemResult(mc.player.getInventory().getSelectedSlot(), -1);
            if (attackWhenHolding.get() == AttackItems.Weapons)
                weaponResult = InvUtils.find(this::acceptableWeapon, 0, 8);

            if (shouldShieldBreak()) {
                FindItemResult axeResult = InvUtils.find(itemStack -> itemStack.getItem() instanceof AxeItem, 0, 8);
                if (axeResult.found()) weaponResult = axeResult;
            }

            if (!swapped) {
                previousSlot = mc.player.getInventory().getSelectedSlot();
                swapped = true;
            }

            InvUtils.swap(weaponResult.slot(), false);
        }

        if (!acceptableWeapon(mc.player.getMainHandItem())) {
            stopAttacking();
            return;
        }

        attacking = true;
        if (rotation.get() == RotationMode.Always)
            rotateToTarget(primary);

        if (delayCheck() && critCheck() && hitSelectCheck(primary)) {
            for (Entity target : targets) {
                if (!raycast.get() || rotation.get() != RotationMode.Always || isServerLookingAt(target)) {
                    attack(target);
                }
            }
        }
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (event.packet instanceof ServerboundSetCarriedItemPacket) {
            switchTimer = switchDelay.get();
        }
    }

    private void stopAttacking() {
        if (!attacking) return;

        attacking = false;
        if (swapBack.get() && swapped) {
            InvUtils.swap(previousSlot, false);
            swapped = false;
        }
    }

    private boolean shouldShieldBreak() {
        for (Entity target : targets) {
            if (target instanceof Player player) {
                if (player.isBlocking() && shieldMode.get() == ShieldMode.Break) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean entityCheck(Entity entity) {
        if (entity.equals(mc.player) || entity.equals(mc.getCameraEntity())) return false;
        if ((entity instanceof LivingEntity livingEntity && livingEntity.isDeadOrDying()) || !entity.isAlive())
            return false;

        AABB hitbox = entity.getBoundingBox();
        if (!PlayerUtils.isWithin(
            Mth.clamp(mc.player.getX(), hitbox.minX, hitbox.maxX),
            Mth.clamp(mc.player.getY(), hitbox.minY, hitbox.maxY),
            Mth.clamp(mc.player.getZ(), hitbox.minZ, hitbox.maxZ),
            range.get()
        )) return false;

        if (!entities.get().contains(entity.getType())) return false;
        if (fov.get() < 360.0) {
            double yawDiff = Math.abs(Mth.wrapDegrees((float) (Rotations.getYaw(entity) - mc.player.getYRot())));
            if (yawDiff > fov.get() / 2.0) return false;
        }
        if (ignoreNamed.get() && entity.hasCustomName()) return false;
        if (!PlayerUtils.canSeeEntity(entity) && (wallsRange.get() <= 0.0 || !PlayerUtils.isWithin(entity, wallsRange.get()))) return false;
        if (ignoreTamed.get()) {
            if (entity instanceof OwnableEntity tameable
                && tameable.getOwner() != null
                && tameable.getOwner().equals(mc.player)
            ) return false;
        }
        if (ignorePassive.get()) {
            if (entity instanceof EnderMan enderman && !enderman.isCreepy()) return false;
            if ((entity instanceof Piglin || entity instanceof ZombifiedPiglin || entity instanceof Wolf) && !((Mob) entity).isAggressive())
                return false;
        }
        if (entity instanceof Player player) {
            if (player.isCreative()) return false;
            if (!Friends.get().shouldAttack(player)) return false;
            if (Teams.isTeammate(player)) return false;
            if (AntiBot.isBot(player)) return false;
            if (shieldMode.get() == ShieldMode.Ignore && player.isBlocking()) return false;
            if (player instanceof FakePlayerEntity fakePlayer && fakePlayer.noHit) return false;
        }
        if (entity instanceof LivingEntity livingEntity) {
            // Hostile mobs with baby variants (zombies, piglins, hoglins, zoglins)
            if (entity instanceof Zombie || entity instanceof Piglin
                || entity instanceof Hoglin || entity instanceof Zoglin) {
                return hostileMobAgeFilter.get().test(livingEntity);
            }
            // Passive mobs with baby variants (animals, villagers)
            if (entity instanceof AgeableMob && (!(entity instanceof Frog || entity instanceof Parrot))) {
                return passiveMobAgeFilter.get().test(livingEntity);
            }
        }
        return true;
    }

    private boolean delayCheck() {
        if (switchTimer > 0) {
            switchTimer--;
            return false;
        }

        float delay = (customDelay.get()) ? hitDelay.get() : 0.5f;
        if (tpsSync.get()) delay /= (TickRate.INSTANCE.getTickRate() / 20);

        if (customDelay.get()) {
            if (hitTimer < delay) {
                hitTimer++;
                return false;
            }
        } else if (mc.player.getAttackStrengthScale(delay) < 1) {
            return false;
        }

        if (jitterTimer > 0) {
            jitterTimer--;
            return false;
        }
        return true;
    }

    private void attack(Entity target) {
        if (rotation.get() == RotationMode.OnHit)
            rotateToTarget(target);

        boolean landHit = hitChance.get() >= 100 || ThreadLocalRandom.current().nextInt(100) < hitChance.get();

        if (landHit) {
            boolean resetSprint = sprintReset.get() && mc.player.isSprinting() && mc.getConnection() != null;
            if (resetSprint) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            }

            mc.gameMode.attack(mc.player, target);
            mc.player.swing(InteractionHand.MAIN_HAND);

            if (resetSprint) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
            }
        } else {
            // Organic whiff swing
            mc.player.swing(InteractionHand.MAIN_HAND);
        }

        hitTimer = 0;
        int maxJitter = delayJitter.get();
        jitterTimer = maxJitter > 0 ? ThreadLocalRandom.current().nextInt(maxJitter + 1) : 0;
    }

    private void rotateToTarget(Entity target) {
        double yaw;
        double pitch;

        if (smartAim.get()) {
            Vec3 eye = mc.player.getEyePosition();
            AABB box = target.getBoundingBox();
            Vec3 closest = new Vec3(
                Mth.clamp(eye.x, box.minX, box.maxX),
                Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ)
            );
            yaw = Rotations.getYaw(closest);
            pitch = Rotations.getPitch(closest);
        } else {
            yaw = Rotations.getYaw(target);
            pitch = Rotations.getPitch(target, Target.Body);
        }

        double jitter = aimJitter.get();
        if (jitter > 0.0) {
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            yaw += rng.nextDouble(-jitter, jitter);
            pitch = Mth.clamp(pitch + rng.nextDouble(-jitter * 0.6, jitter * 0.6), -90.0, 90.0);
        }

        Rotations.rotate(yaw, pitch);
    }

    private boolean isServerLookingAt(Entity target) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 dir = Vec3.directionFromRotation(Rotations.serverPitch, Rotations.serverYaw);
        Vec3 end = eye.add(dir.scale(range.get() + 0.35));

        double expand = target.getPickRadius() + Modules.get().get(Hitboxes.class).getEntityValue(target) + 0.08;
        AABB box = target.getBoundingBox().inflate(expand);
        return box.contains(eye) || box.clip(eye, end).isPresent();
    }

    private boolean hitSelectCheck(Entity primary) {
        return switch (hitSelect.get()) {
            case Off -> true;
            case Pause -> !(primary instanceof LivingEntity living) || living.hurtTime <= hitSelectHurtTime.get();
            case Reduce -> {
                // Attack immediately when taking knockback or if enemy is close/retreating; otherwise wait briefly to win trades
                if (mc.player.hurtTime > 0) yield true;
                if (!(primary instanceof LivingEntity living)) yield true;
                yield living.hurtTime == 0 && mc.player.distanceTo(primary) <= Math.max(2.6, range.get() - 0.3);
            }
        };
    }

    private void tryFailSwing() {
        if (!failSwing.get() || !acceptableWeapon(mc.player.getMainHandItem())) return;
        if (!delayCheck()) return;

        double maxFailRange = Math.max(range.get(), failSwingRange.get());
        Entity nearby = TargetUtils.get(entity -> {
            if (entity.equals(mc.player) || entity.equals(mc.getCameraEntity())) return false;
            if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isDeadOrDying()) return false;
            if (!entities.get().contains(entity.getType())) return false;
            if (entity instanceof Player p && (p.isCreative() || !Friends.get().shouldAttack(p) || Teams.isTeammate(p) || AntiBot.isBot(p))) return false;
            double d = mc.player.distanceTo(entity);
            return d > range.get() && d <= maxFailRange && PlayerUtils.canSeeEntity(entity);
        }, priority.get());

        if (nearby != null) {
            if (rotation.get() == RotationMode.Always) rotateToTarget(nearby);
            mc.player.swing(InteractionHand.MAIN_HAND);
            hitTimer = 0;
        }
    }

    private boolean critCheck() {
        if (!smartCrit.get()) return true;
        boolean skip = mc.player.getAbilities().flying
            || mc.player.isFallFlying()
            || mc.player.hasEffect(MobEffects.BLINDNESS)
            || mc.player.onClimbable()
            || mc.player.isInLava()
            || mc.player.isInWater()
            || mc.level.getBlockState(mc.player.blockPosition()).is(Blocks.COBWEB);
        if (skip) return true;
        if (mc.player.onGround() && !mc.options.keyJump.isDown()) return true;
        return !mc.player.onGround() && mc.player.fallDistance > 0.0f;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderTarget.get() || targets.isEmpty()) return;
        Entity primary = targets.getFirst();
        if (primary == null || !primary.isAlive()) return;

        double cx = Mth.lerp(event.tickDelta, primary.xo, primary.getX());
        double cy = Mth.lerp(event.tickDelta, primary.yo, primary.getY());
        double cz = Mth.lerp(event.tickDelta, primary.zo, primary.getZ());
        double height = primary.getBbHeight();
        double radius = primary.getBbWidth() * 0.72;

        double wave = (Math.sin(System.currentTimeMillis() / 260.0) + 1.0) * 0.5;
        double ringY = cy + wave * height;

        SettingColor c = targetEspColor.get();
        Color trailColor = new Color(c.r, c.g, c.b, (int) (c.a * 0.45));
        int segments = 40;

        int prev = -1;
        int first = -1;
        for (int i = 0; i < segments; i++) {
            double angle = (2.0 * Math.PI * i) / segments;
            double x = cx + Math.cos(angle) * radius;
            double z = cz + Math.sin(angle) * radius;
            event.renderer.lines.ensureLineCapacity();
            int idx = event.renderer.lines.vec3(x, ringY, z).color(c).next();
            if (first == -1) first = idx;
            if (prev != -1) event.renderer.lines.line(prev, idx);
            prev = idx;
        }
        if (prev != -1 && first != -1) {
            event.renderer.lines.line(prev, first);
        }

        // Secondary ghost ring for smooth trail feel
        double trailY = cy + ((Math.sin((System.currentTimeMillis() - 90) / 260.0) + 1.0) * 0.5) * height;
        prev = -1;
        first = -1;
        for (int i = 0; i < segments; i++) {
            double angle = (2.0 * Math.PI * i) / segments;
            double x = cx + Math.cos(angle) * radius;
            double z = cz + Math.sin(angle) * radius;
            event.renderer.lines.ensureLineCapacity();
            int idx = event.renderer.lines.vec3(x, trailY, z).color(trailColor).next();
            if (first == -1) first = idx;
            if (prev != -1) event.renderer.lines.line(prev, idx);
            prev = idx;
        }
        if (prev != -1 && first != -1) {
            event.renderer.lines.line(prev, first);
        }
    }

    private boolean acceptableWeapon(ItemStack stack) {
        if (shouldShieldBreak()) return stack.getItem() instanceof AxeItem;
        if (attackWhenHolding.get() == AttackItems.All) return true;

        if (weapons.get().contains(Items.DIAMOND_SWORD) && stack.is(ItemTags.SWORDS)) return true;
        if (weapons.get().contains(Items.DIAMOND_AXE) && stack.is(ItemTags.AXES)) return true;
        if (weapons.get().contains(Items.DIAMOND_PICKAXE) && stack.is(ItemTags.PICKAXES)) return true;
        if (weapons.get().contains(Items.DIAMOND_SHOVEL) && stack.is(ItemTags.SHOVELS)) return true;
        if (weapons.get().contains(Items.DIAMOND_HOE) && stack.is(ItemTags.HOES)) return true;
        if (weapons.get().contains(Items.MACE) && stack.getItem() instanceof MaceItem) return true;
        if (weapons.get().contains(Items.DIAMOND_SPEAR) && stack.is(ItemTags.SPEARS)) return true;
        return weapons.get().contains(Items.TRIDENT) && stack.getItem() instanceof TridentItem;
    }

    public Entity getTarget() {
        if (!targets.isEmpty()) return targets.getFirst();
        return null;
    }

    @Override
    public String getInfoString() {
        if (!targets.isEmpty()) return EntityUtils.getName(getTarget());
        return null;
    }

    public enum AttackItems {
        Weapons,
        All
    }

    public enum RotationMode {
        Always,
        OnHit,
        None
    }

    public enum ShieldMode {
        Ignore,
        Break,
        None
    }

    public enum HitSelectMode {
        Off,
        Reduce,
        Pause
    }
}
