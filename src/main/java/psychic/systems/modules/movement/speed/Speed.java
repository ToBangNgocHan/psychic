/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.movement.speed;

import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.movement.speed.modes.GrimCollide;
import psychic.systems.modules.movement.speed.modes.LegitHop;
import psychic.systems.modules.movement.speed.modes.Strafe;
import psychic.systems.modules.movement.speed.modes.Vanilla;
import psychic.systems.modules.world.Timer;
import psychic.utils.player.PlayerUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.MoverType;

public class Speed extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<SpeedModes> speedMode = sgGeneral.add(new EnumSetting.Builder<SpeedModes>()
        .name("mode")
        .description("The method of applying speed.")
        .defaultValue(SpeedModes.Vanilla)
        .onModuleActivated(speedModesSetting -> onSpeedModeChanged(speedModesSetting.get()))
        .onChanged(this::onSpeedModeChanged)
        .build()
    );

    public final Setting<Double> vanillaSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("vanilla-speed")
        .description("The speed in blocks per second.")
        .defaultValue(5.6)
        .min(0)
        .sliderMax(20)
        .visible(() -> speedMode.get() == SpeedModes.Vanilla)
        .build()
    );

    public final Setting<Double> ncpSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("strafe-speed")
        .description("The speed.")
        .visible(() -> speedMode.get() == SpeedModes.Strafe)
        .defaultValue(1.6)
        .min(0)
        .sliderMax(3)
        .build()
    );

    public final Setting<Boolean> ncpSpeedLimit = sgGeneral.add(new BoolSetting.Builder()
        .name("speed-limit")
        .description("Limits your speed on servers with very strict anticheats.")
        .visible(() -> speedMode.get() == SpeedModes.Strafe)
        .defaultValue(false)
        .build()
    );

    public final Setting<Double> grimBoost = sgGeneral.add(new DoubleSetting.Builder()
        .name("grim-boost")
        .description("Speed impulse per nearby colliding living entity (LiquidBounce GrimCollide).")
        .visible(() -> speedMode.get() == SpeedModes.GrimCollide)
        .defaultValue(0.08)
        .range(0.01, 0.25)
        .sliderRange(0.02, 0.16)
        .build()
    );

    public final Setting<Double> grimExpand = sgGeneral.add(new DoubleSetting.Builder()
        .name("grim-expand")
        .description("Hitbox expansion radius used to detect nearby entities in GrimCollide mode.")
        .visible(() -> speedMode.get() == SpeedModes.GrimCollide)
        .defaultValue(1.0)
        .range(0.2, 2.0)
        .sliderRange(0.3, 1.5)
        .build()
    );

    public final Setting<Boolean> legitFastFall = sgGeneral.add(new BoolSetting.Builder()
        .name("legit-fast-fall")
        .description("Applies a subtle downward pull after jump apex in LegitHop mode.")
        .visible(() -> speedMode.get() == SpeedModes.LegitHop)
        .defaultValue(true)
        .build()
    );

    public final Setting<Double> timer = sgGeneral.add(new DoubleSetting.Builder()
        .name("timer")
        .description("Timer override.")
        .defaultValue(1)
        .min(0.01)
        .sliderMin(0.01)
        .sliderMax(10)
        .build()
    );

    public final Setting<Boolean> inLiquids = sgGeneral.add(new BoolSetting.Builder()
        .name("in-liquids")
        .description("Uses speed when in lava or water.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> whenSneaking = sgGeneral.add(new BoolSetting.Builder()
        .name("when-sneaking")
        .description("Uses speed when sneaking.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> vanillaOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-ground")
        .description("Uses speed only when standing on a block.")
        .visible(() -> speedMode.get() == SpeedModes.Vanilla)
        .defaultValue(false)
        .build()
    );

    private SpeedMode currentMode;

    public Speed() {
        super(Categories.Movement, "speed", "Modifies your movement speed when moving on the ground.");

        onSpeedModeChanged(speedMode.get());
    }

    @Override
    public void onActivate() {
        currentMode.onActivate();
    }

    @Override
    public void onDeactivate() {
        Modules.get().get(Timer.class).setOverride(Timer.OFF);
        currentMode.onDeactivate();
    }

    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (event.type != MoverType.SELF || stopSpeed()) return;

        if (timer.get() != Timer.OFF) {
            Modules.get().get(Timer.class).setOverride(PlayerUtils.isMoving() ? timer.get() : Timer.OFF);
        }

        currentMode.onMove(event);
    }

    @EventHandler
    private void onPreTick(TickEvent.Pre event) {
        if (stopSpeed()) return;

        currentMode.onTick();
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) currentMode.onRubberband();
    }

    private void onSpeedModeChanged(SpeedModes mode) {
        switch (mode) {
            case Vanilla -> currentMode = new Vanilla();
            case Strafe -> currentMode = new Strafe();
            case GrimCollide -> currentMode = new GrimCollide();
            case LegitHop -> currentMode = new LegitHop();
        }
    }

    private boolean stopSpeed() {
        if (mc.player.isFallFlying() || mc.player.onClimbable() || mc.player.getVehicle() != null) return true;
        if (!whenSneaking.get() && mc.player.isShiftKeyDown()) return true;
        if (vanillaOnGround.get() && !mc.player.onGround() && speedMode.get() == SpeedModes.Vanilla) return true;
        return !inLiquids.get() && (mc.player.isInWater() || mc.player.isInLava());
    }

    @Override
    public String getInfoString() {
        return currentMode.getHudString();
    }
}
