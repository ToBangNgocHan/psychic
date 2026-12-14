/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.movement;

import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.mixin.ClientboundSetEntityMotionPacketAccessor;
import psychic.mixininterface.IVec3;
import psychic.settings.BoolSetting;
import psychic.settings.DoubleSetting;
import psychic.settings.EnumSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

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
        .visible(() -> knockback.get() && knockbackMode.get() == KnockbackMode.Standard)
        .build()
    );

    public final Setting<Double> knockbackVertical = sgGeneral.add(new DoubleSetting.Builder()
        .name("knockback-vertical")
        .description("How much vertical knockback you will take.")
        .defaultValue(0)
        .sliderMax(1)
        .visible(() -> knockback.get() && knockbackMode.get() == KnockbackMode.Standard)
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

    public Velocity() {
        super(Categories.Movement, "velocity", "Prevents you from being moved by external forces.");
    }

    @Override
    public void onActivate() {
        flagCooldown = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;
        if (flagCooldown > 0) flagCooldown--;

        if (knockback.get() && knockbackMode.get() == KnockbackMode.JumpReset && flagCooldown == 0) {
            if (mc.player.hurtTime == 9 && mc.player.onGround() && !mc.player.isInWater() && !mc.player.isInLava()) {
                mc.player.jumpFromGround();
            }
        }

        if (!sinking.get()) return;
        if (mc.options.keyJump.isDown() || mc.options.keyShift.isDown()) return;

        if ((mc.player.isInWater() || mc.player.isInLava()) && mc.player.getDeltaMovement().y < 0) {
            ((IVec3) mc.player.getDeltaMovement()).meteor$setY(0);
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (mc.player == null) return;

        if (pauseOnFlag.get() && event.packet instanceof ClientboundPlayerPositionPacket) {
            flagCooldown = 6;
            return;
        }

        if (flagCooldown > 0) return;
        if (pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isInLava())) return;
        if (pauseOnFire.get() && mc.player.isOnFire() && mc.player.hurtTime > 0) return;

        if (knockback.get() && event.packet instanceof ClientboundSetEntityMotionPacket packet
            && packet.id() == mc.player.getId()) {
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
                case JumpReset -> {
                    // Handled smoothly in onTick via legit jump-reset
                }
            }
        }
    }

    public enum KnockbackMode {
        Standard,
        Cancel,
        JumpReset,
        Redirect
    }

    public double getHorizontal(Setting<Double> setting) {
        return isActive() ? setting.get() : 1;
    }

    public double getVertical(Setting<Double> setting) {
        return isActive() ? setting.get() : 1;
    }
}
