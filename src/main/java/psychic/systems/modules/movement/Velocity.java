/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.movement;

import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.mixin.ClientboundSetEntityMotionPacketAccessor;
import psychic.mixininterface.IVec3;
import psychic.settings.BoolSetting;
import psychic.settings.DoubleSetting;
import psychic.settings.EnumSetting;
import psychic.settings.IntSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.combat.AntiBot;
import psychic.systems.modules.combat.Teams;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public class Velocity extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Boolean> knockback = sgGeneral.add(new BoolSetting.Builder()
        .name("knockback")
        .description("Modifies the amount of knockback you take from attacks.")
        .defaultValue(true)
        .build()
    );

    public final Setting<KnockbackMode> knockbackMode = sgGeneral.add(new EnumSetting.Builder<KnockbackMode>()
        .name("knockback-mode")
        .description("How incoming attack knockback is handled.")
        .defaultValue(KnockbackMode.Standard)
        .visible(knockback::get)
        .build()
    );

    public final Setting<Double> knockbackHorizontal = sgGeneral.add(new DoubleSetting.Builder()
        .name("knockback-horizontal")
        .description("How much horizontal knockback you will take.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(() -> knockback.get() && (knockbackMode.get() == KnockbackMode.Standard || knockbackMode.get() == KnockbackMode.Delay))
        .build()
    );

    public final Setting<Double> knockbackVertical = sgGeneral.add(new DoubleSetting.Builder()
        .name("knockback-vertical")
        .description("How much vertical knockback you will take.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(() -> knockback.get() && (knockbackMode.get() == KnockbackMode.Standard || knockbackMode.get() == KnockbackMode.Delay))
        .build()
    );

    public final Setting<Integer> chance = sgGeneral.add(new IntSetting.Builder()
        .name("chance")
        .description("Probability (%) that knockback modification triggers.")
        .defaultValue(100)
        .range(1, 100)
        .sliderRange(1, 100)
        .visible(knockback::get)
        .build()
    );

    public final Setting<Double> reduceFactor = sgGeneral.add(new DoubleSetting.Builder()
        .name("reduce-factor")
        .description("Horizontal velocity multiplier when AttackReduce triggers (0.6 matches vanilla sprint-hit).")
        .defaultValue(0.6)
        .range(0.1, 1.0)
        .sliderRange(0.2, 1.0)
        .visible(() -> knockback.get() && knockbackMode.get() == KnockbackMode.AttackReduce)
        .build()
    );

    public final Setting<Integer> delayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ticks")
        .description("Number of ticks to delay incoming knockback in Delay mode.")
        .defaultValue(3)
        .range(1, 10)
        .sliderRange(1, 10)
        .visible(() -> knockback.get() && knockbackMode.get() == KnockbackMode.Delay)
        .build()
    );

    public final Setting<Boolean> pauseOnFlag = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-on-flag")
        .description("Briefly pauses velocity after a server rubberband to prevent anti-cheat loops.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> pauseInLiquids = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-in-liquids")
        .description("Pauses velocity while in water or lava.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> pauseOnFire = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-on-fire")
        .description("Pauses velocity when taking fire damage.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> explosions = sgGeneral.add(new BoolSetting.Builder()
        .name("explosions")
        .description("Modifies your knockback from explosions.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Double> explosionsHorizontal = sgGeneral.add(new DoubleSetting.Builder()
        .name("explosions-horizontal")
        .description("How much velocity you will take from explosions horizontally.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(explosions::get)
        .build()
    );

    public final Setting<Double> explosionsVertical = sgGeneral.add(new DoubleSetting.Builder()
        .name("explosions-vertical")
        .description("How much velocity you will take from explosions vertically.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(explosions::get)
        .build()
    );

    public final Setting<Boolean> liquids = sgGeneral.add(new BoolSetting.Builder()
        .name("liquids")
        .description("Modifies the amount you are pushed by flowing liquids.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Double> liquidsHorizontal = sgGeneral.add(new DoubleSetting.Builder()
        .name("liquids-horizontal")
        .description("How much velocity you will take from liquids horizontally.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(liquids::get)
        .build()
    );

    public final Setting<Double> liquidsVertical = sgGeneral.add(new DoubleSetting.Builder()
        .name("liquids-vertical")
        .description("How much velocity you will take from liquids vertically.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(liquids::get)
        .build()
    );

    public final Setting<Boolean> entityPush = sgGeneral.add(new BoolSetting.Builder()
        .name("entity-push")
        .description("Modifies the amount you are pushed by entities.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Double> entityPushAmount = sgGeneral.add(new DoubleSetting.Builder()
        .name("entity-push-amount")
        .description("How much you will be pushed.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(entityPush::get)
        .build()
    );

    public final Setting<Boolean> blocks = sgGeneral.add(new BoolSetting.Builder()
        .name("blocks")
        .description("Prevents you from being pushed out of blocks.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> sinking = sgGeneral.add(new BoolSetting.Builder()
        .name("sinking")
        .description("Prevents you from sinking in liquids.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> fishing = sgGeneral.add(new BoolSetting.Builder()
        .name("fishing")
        .description("Prevents you from being pulled by fishing rods.")
        .defaultValue(false)
        .build()
    );

    private int flagCooldown;
    private Vec3 delayedVelocity;
    private int delayedTimer;

    public Velocity() {
        super(Categories.Movement, "velocity", "Prevents you from being moved by external forces.");
    }

    @Override
    public void onActivate() {
        flagCooldown = 0;
        delayedVelocity = null;
        delayedTimer = 0;
    }

    @Override
    public void onDeactivate() {
        delayedVelocity = null;
        delayedTimer = 0;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        delayedVelocity = null;
        delayedTimer = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;
        if (flagCooldown > 0) flagCooldown--;

        // Apply delayed velocity when countdown finishes
        if (delayedVelocity != null) {
            if (--delayedTimer <= 0) {
                Vec3 cur = mc.player.getDeltaMovement();
                double vx = cur.x + (delayedVelocity.x - cur.x) * knockbackHorizontal.get();
                double vy = cur.y + (delayedVelocity.y - cur.y) * knockbackVertical.get();
                double vz = cur.z + (delayedVelocity.z - cur.z) * knockbackHorizontal.get();
                mc.player.setDeltaMovement(vx, vy, vz);
                delayedVelocity = null;
            }
        }

        if (knockback.get() && flagCooldown == 0) {
            if (knockbackMode.get() == KnockbackMode.JumpReset) {
                if (mc.player.hurtTime == 9 && mc.player.onGround() && !mc.player.isInWater() && !mc.player.isInLava()) {
                    if (chance.get() >= 100 || ThreadLocalRandom.current().nextInt(100) < chance.get()) {
                        mc.player.jumpFromGround();
                    }
                }
            } else if (knockbackMode.get() == KnockbackMode.AttackReduce && mc.player.hurtTime == 9) {
                if (chance.get() >= 100 || ThreadLocalRandom.current().nextInt(100) < chance.get()) {
                    tryAttackReduce();
                }
            }
        }

        if (!sinking.get()) return;
        if (mc.options.keyJump.isDown() || mc.options.keyShift.isDown()) return;

        if ((mc.player.isInWater() || mc.player.isInLava()) && mc.player.getDeltaMovement().y < 0) {
            ((IVec3) mc.player.getDeltaMovement()).meteor$setY(0);
        }
    }

    private void tryAttackReduce() {
        if (mc.level == null || mc.gameMode == null) return;

        Player nearest = null;
        double bestDist = 3.2;
        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isCreative() || player.isSpectator()) continue;
            if (AntiBot.isBot(player) || !Friends.get().shouldAttack(player) || Teams.isTeammate(player)) continue;
            double d = mc.player.distanceTo(player);
            if (d <= bestDist) {
                bestDist = d;
                nearest = player;
            }
        }

        if (nearest != null) {
            mc.gameMode.attack(mc.player, nearest);
            mc.player.swing(InteractionHand.MAIN_HAND);
            double factor = reduceFactor.get();
            Vec3 vel = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(vel.x * factor, vel.y, vel.z * factor);
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (mc.player == null) return;

        if (pauseOnFlag.get() && event.packet instanceof ClientboundPlayerPositionPacket) {
            flagCooldown = 6;
            delayedVelocity = null;
            return;
        }

        if (flagCooldown > 0) return;
        if (pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isInLava())) return;
        if (pauseOnFire.get() && mc.player.isOnFire() && mc.player.hurtTime > 0) return;

        if (knockback.get() && event.packet instanceof ClientboundSetEntityMotionPacket packet
            && packet.id() == mc.player.getId()) {
            if (chance.get() < 100 && ThreadLocalRandom.current().nextInt(100) >= chance.get()) return;

            switch (knockbackMode.get()) {
                case Standard -> {
                    double velX = (packet.movement().x() - mc.player.getDeltaMovement().x) * knockbackHorizontal.get();
                    double velY = (packet.movement().y() - mc.player.getDeltaMovement().y) * knockbackVertical.get();
                    double velZ = (packet.movement().z() - mc.player.getDeltaMovement().z) * knockbackHorizontal.get();
                    ((ClientboundSetEntityMotionPacketAccessor) (Object) packet).meteor$setMovement(
                        new Vec3(velX + mc.player.getDeltaMovement().x, velY + mc.player.getDeltaMovement().y, velZ + mc.player.getDeltaMovement().z)
                    );
                }
                case Cancel -> event.cancel();
                case Redirect -> {
                    double speed = Math.hypot(packet.movement().x(), packet.movement().z());
                    double rad = Math.toRadians(mc.player.getYRot());
                    double rx = -Math.sin(rad) * speed;
                    double rz = Math.cos(rad) * speed;
                    ((ClientboundSetEntityMotionPacketAccessor) (Object) packet).meteor$setMovement(
                        new Vec3(rx, packet.movement().y(), rz)
                    );
                }
                case Delay -> {
                    event.cancel();
                    delayedVelocity = packet.movement();
                    delayedTimer = delayTicks.get();
                }
                case JumpReset, AttackReduce -> {
                    // Handled in onTick on the hurt frame
                }
            }
        }
    }

    public enum KnockbackMode {
        Standard,
        Cancel,
        JumpReset,
        AttackReduce,
        Delay,
        Redirect
    }

    public double getHorizontal(Setting<Double> setting) {
        return isActive() ? setting.get() : 1;
    }

    public double getVertical(Setting<Double> setting) {
        return isActive() ? setting.get() : 1;
    }
}
