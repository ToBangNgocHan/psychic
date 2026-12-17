/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack ElytraFly features: Control mode (Aim/Jump/GlideSpeed/Off ascend),
 * Firework mode (Dynamic/Static delay, Strict Grim safety, Inventory refill, Highway yaw & pitch lock),
 * Takeoff descending + timer slow, AutoRedeploy, and PauseInLiquids.
 */

package psychic.systems.modules.movement.elytrafly;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import psychic.utils.player.Rotations;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import psychic.Psychic;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.mixin.BlockBehaviourAccessor;
import psychic.mixininterface.IVec3;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.movement.elytrafly.modes.*;
import psychic.systems.modules.player.ChestSwap;
import psychic.systems.modules.render.Freecam;
import psychic.systems.modules.world.Timer;

public class ElytraFly extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgGrimControl = settings.createGroup("Grim Control");
    private final SettingGroup sgFirework = settings.createGroup("Firework & Boost");
    private final SettingGroup sgTakeoff = settings.createGroup("Takeoff & Safety");
    private final SettingGroup sgInventory = settings.createGroup("Inventory");
    private final SettingGroup sgAutopilot = settings.createGroup("Autopilot");

    // General

    public final Setting<ElytraFlightModes> flightMode = sgGeneral.add(new EnumSetting.Builder<ElytraFlightModes>()
        .name("mode")
        .description("The mode of flying (Control & Firework inspired by RusherHack).")
        .defaultValue(ElytraFlightModes.Control)
        .onModuleActivated(flightModesSetting -> onModeChanged(flightModesSetting.get()))
        .onChanged(this::onModeChanged)
        .build()
    );

    public final Setting<AscendMode> controlAscend = sgGeneral.add(new EnumSetting.Builder<AscendMode>()
        .name("ascend")
        .description("How altitude is controlled in Control mode (Aim, Jump, GlideSpeed, Off).")
        .defaultValue(AscendMode.Jump)
        .visible(() -> flightMode.get() == ElytraFlightModes.Control)
        .build()
    );

    public final Setting<Double> fallMultiplier = sgGeneral.add(new DoubleSetting.Builder()
        .name("fall-multiplier")
        .description("Controls how fast you go down naturally.")
        .defaultValue(0.01)
        .min(0)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Double> horizontalSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("horizontal-speed")
        .description("How fast you fly horizontally.")
        .defaultValue(1.4)
        .min(0)
        .sliderMax(4.0)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Double> verticalSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("vertical-speed")
        .description("How fast you go up and down.")
        .defaultValue(1.0)
        .min(0)
        .sliderMax(3.0)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Boolean> acceleration = sgGeneral.add(new BoolSetting.Builder()
        .name("acceleration")
        .description("Smoothly ramps up horizontal speed up to your max speed.")
        .defaultValue(false)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Double> accelerationStep = sgGeneral.add(new DoubleSetting.Builder()
        .name("acceleration-step")
        .min(0.1)
        .max(5)
        .defaultValue(1)
        .visible(() -> acceleration.get() && isDirectControlMode())
        .build()
    );

    public final Setting<Double> accelerationMin = sgGeneral.add(new DoubleSetting.Builder()
        .name("acceleration-start")
        .min(0.1)
        .defaultValue(0.2)
        .visible(() -> acceleration.get() && isDirectControlMode())
        .build()
    );

    public final Setting<Boolean> autoHover = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-hover")
        .description("Automatically hover 0.3 blocks off ground when holding shift.")
        .defaultValue(false)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Boolean> noCrash = sgGeneral.add(new BoolSetting.Builder()
        .name("no-crash")
        .description("Stops you from flying into walls.")
        .defaultValue(false)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Integer> crashLookAhead = sgGeneral.add(new IntSetting.Builder()
        .name("crash-look-ahead")
        .description("Distance to look ahead when flying.")
        .defaultValue(5)
        .range(1, 15)
        .sliderMin(1)
        .visible(() -> noCrash.get() && isDirectControlMode())
        .build()
    );

    private final Setting<Boolean> instaDrop = sgGeneral.add(new BoolSetting.Builder()
        .name("insta-drop")
        .description("Makes you drop out of flight instantly when disabled.")
        .defaultValue(false)
        .visible(() -> flightMode.get() != ElytraFlightModes.Bounce)
        .build()
    );

    // Pitch40 settings

    public final Setting<Double> pitch40lowerBounds = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch40-lower-bounds")
        .description(
            "The bottom height boundary for pitch40. You must be at least 40 blocks above this boundary when starting the module.\n" +
                "After descending below this boundary you will start pitching upwards."
        )
        .defaultValue(180)
        .min(-128)
        .sliderMax(360)
        .visible(() -> flightMode.get() == ElytraFlightModes.Pitch40)
        .build()
    );

    public final Setting<Double> pitch40upperBounds = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch40-upper-bounds")
        .description(
            "The upper height boundary for pitch40. You must be above this boundary when starting the module.\n" +
                "When ascending above this boundary, if you are not already, you will start pitching downwards."
        )
        .defaultValue(220)
        .min(-128)
        .sliderMax(360)
        .visible(() -> flightMode.get() == ElytraFlightModes.Pitch40)
        .build()
    );

    public final Setting<Double> pitch40rotationSpeedUp = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch40-rotate-speed-up")
        .description("The speed for pitch rotation upwards (degrees per tick).")
        .defaultValue(5.45)
        .min(1)
        .sliderMax(20)
        .visible(() -> flightMode.get() == ElytraFlightModes.Pitch40)
        .build()
    );

    public final Setting<Double> pitch40rotationSpeedDown = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch40-rotate-speed-down")
        .description("The speed for pitch rotation downwards (degrees per tick).")
        .defaultValue(0.90)
        .min(0.5)
        .sliderMax(2)
        .visible(() -> flightMode.get() == ElytraFlightModes.Pitch40)
        .build()
    );

    // Bounce settings

    public final Setting<Boolean> autoJump = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-jump")
        .description("Automatically jumps for you.")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<LockMode> yawLockMode = sgGeneral.add(new EnumSetting.Builder<LockMode>()
        .name("yaw-lock")
        .description("Whether to enable yaw lock in Bounce mode.")
        .defaultValue(LockMode.Smart)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Double> yaw = sgGeneral.add(new DoubleSetting.Builder()
        .name("yaw")
        .description("The yaw angle to look at when using simple rotation lock in bounce mode.")
        .defaultValue(0)
        .range(0, 360)
        .sliderRange(0, 360)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce && yawLockMode.get() == LockMode.Simple)
        .build()
    );

    public final Setting<Boolean> lockPitch = sgGeneral.add(new BoolSetting.Builder()
        .name("pitch-lock")
        .description("Whether to lock your pitch angle.")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Boolean> bounceSmartPitch = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-pitch")
        .description("Lambda-style smart bounce pitch (90° near ground/peak, 4° when descending fast).")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce && lockPitch.get())
        .build()
    );

    public final Setting<Double> pitch = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch")
        .description("The pitch angle to look at when using manual pitch lock in bounce mode.")
        .defaultValue(85)
        .range(0, 90)
        .sliderRange(0, 90)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce && lockPitch.get() && !bounceSmartPitch.get())
        .build()
    );

    public final Setting<Boolean> restart = sgGeneral.add(new BoolSetting.Builder()
        .name("restart")
        .description("Restarts flying with the elytra when rubberbanding.")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Integer> restartDelay = sgGeneral.add(new IntSetting.Builder()
        .name("restart-delay")
        .description("How many ticks to wait before restarting the elytra again after rubberbanding.")
        .defaultValue(7)
        .min(0)
        .sliderRange(0, 20)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce && restart.get())
        .build()
    );

    public final Setting<Boolean> sprint = sgGeneral.add(new BoolSetting.Builder()
        .name("sprint-constantly")
        .description("Sprints all the time. If turned off, it will only sprint when touching the ground.")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Boolean> manualTakeoff = sgGeneral.add(new BoolSetting.Builder()
        .name("manual-takeoff")
        .description("Does not automatically take off in Bounce mode.")
        .defaultValue(false)
        .visible(() -> flightMode.get() == ElytraFlightModes.Bounce)
        .build()
    );

    // Grim Control settings (adapted from Lambda Client)

    public final Setting<Boolean> grimInventory = sgGrimControl.add(new BoolSetting.Builder()
        .name("inventory")
        .description("Allows pulling firework rockets from your main inventory in Grim Control mode.")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.GrimControl)
        .build()
    );

    public final Setting<Double> grimUpAngle = sgGrimControl.add(new DoubleSetting.Builder()
        .name("up-angle")
        .description("Ascent pitch angle (degrees) when holding Jump + movement keys.")
        .defaultValue(45.0)
        .range(0.0, 90.0)
        .sliderRange(5.0, 85.0)
        .decimalPlaces(1)
        .visible(() -> flightMode.get() == ElytraFlightModes.GrimControl)
        .build()
    );

    public final Setting<Double> grimDownAngle = sgGrimControl.add(new DoubleSetting.Builder()
        .name("down-angle")
        .description("Descent pitch angle (degrees) when holding Sneak + movement keys.")
        .defaultValue(20.0)
        .range(0.0, 90.0)
        .sliderRange(5.0, 85.0)
        .decimalPlaces(1)
        .visible(() -> flightMode.get() == ElytraFlightModes.GrimControl)
        .build()
    );

    public final Setting<FlipFlopMode> grimFlipFlopMode = sgGrimControl.add(new EnumSetting.Builder<FlipFlopMode>()
        .name("flip-flop-mode")
        .description("Hover strategy when stationary: None (packet-gap freeze), WithFirework, or Full (yaw flip-flop).")
        .defaultValue(FlipFlopMode.None)
        .visible(() -> flightMode.get() == ElytraFlightModes.GrimControl)
        .build()
    );

    public final Setting<Integer> grimPacketGap = sgGrimControl.add(new IntSetting.Builder()
        .name("packet-gap")
        .description("Ticks between movement packets allowed through while hovering still in Grim Control.")
        .defaultValue(20)
        .range(0, 100)
        .sliderRange(5, 40)
        .visible(() -> flightMode.get() == ElytraFlightModes.GrimControl && grimFlipFlopMode.get() != FlipFlopMode.Full)
        .build()
    );

    // Firework & Rocket Boost settings (RusherHack + Lambda GrimFireworkBox)

    public final Setting<RocketBoostMode> rocketBoostMode = sgFirework.add(new EnumSetting.Builder<RocketBoostMode>()
        .name("rocket-boost")
        .description("Standard vanilla boost or Lambda Grim prediction-box rocket speed boost.")
        .defaultValue(RocketBoostMode.Standard)
        .build()
    );

    public final Setting<Double> rocketSpeed = sgFirework.add(new DoubleSetting.Builder()
        .name("rocket-speed")
        .description("Base firework rocket speed multiplier.")
        .defaultValue(1.0)
        .range(0.5, 2.0)
        .sliderRange(0.8, 1.5)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<Double> maxGrimBoost = sgFirework.add(new DoubleSetting.Builder()
        .name("max-grim-boost")
        .description("Maximum additional velocity claimed from Grim's firework prediction box.")
        .defaultValue(1.5)
        .range(0.0, 3.0)
        .sliderRange(0.0, 3.0)
        .decimalPlaces(2)
        .visible(() -> rocketBoostMode.get() == RocketBoostMode.Grim)
        .build()
    );

    public final Setting<Double> fireworkSafetyMargin = sgFirework.add(new DoubleSetting.Builder()
        .name("safety-margin")
        .description("Seconds subtracted from firework flight duration to account for ping variation.")
        .defaultValue(0.2)
        .range(0.0, 2.0)
        .sliderRange(0.0, 1.0)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<FireworkDelayMode> fireworkDelayMode = sgFirework.add(new EnumSetting.Builder<FireworkDelayMode>()
        .name("delay-mode")
        .description("Dynamic fires only when speed/altitude drops; Static fires on a fixed interval.")
        .defaultValue(FireworkDelayMode.Dynamic)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework)
        .build()
    );

    public final Setting<Double> fireworkMinSpeed = sgFirework.add(new DoubleSetting.Builder()
        .name("min-speed")
        .description("Minimum horizontal speed (blocks/sec) before firing the next firework in Dynamic mode.")
        .defaultValue(22.0)
        .range(5.0, 45.0)
        .sliderRange(10.0, 35.0)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework && fireworkDelayMode.get() == FireworkDelayMode.Dynamic)
        .build()
    );

    public final Setting<Double> fireworkStaticDelay = sgFirework.add(new DoubleSetting.Builder()
        .name("static-delay")
        .description("Seconds between firework rockets in Static mode.")
        .defaultValue(3.5)
        .range(0.5, 15.0)
        .sliderRange(1.0, 10.0)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework && fireworkDelayMode.get() == FireworkDelayMode.Static)
        .build()
    );

    public final Setting<Boolean> fireworkStrict = sgFirework.add(new BoolSetting.Builder()
        .name("strict")
        .description("Avoids wasting rockets when one is already boosting you or while using/eating items (recommended for Grim/2b2t).")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework)
        .build()
    );

    public final Setting<Boolean> fireworkInventory = sgFirework.add(new BoolSetting.Builder()
        .name("inventory")
        .description("Automatically pulls firework rockets from main inventory into your hotbar.")
        .defaultValue(true)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework)
        .build()
    );

    public final Setting<HighwayYawLock> fireworkYawLock = sgFirework.add(new EnumSetting.Builder<HighwayYawLock>()
        .name("highway-yaw-lock")
        .description("Optionally locks yaw to Cardinal (90°) or Highway (45°) axes during Firework flight.")
        .defaultValue(HighwayYawLock.None)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework)
        .build()
    );

    public final Setting<Boolean> fireworkPitchLock = sgFirework.add(new BoolSetting.Builder()
        .name("pitch-lock")
        .description("Stabilizes pitch during Firework highway flight and gently climbs if below minimum height.")
        .defaultValue(false)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework)
        .build()
    );

    public final Setting<Double> fireworkPitch = sgFirework.add(new DoubleSetting.Builder()
        .name("cruise-pitch")
        .description("Target cruise pitch angle (degrees) when Firework pitch lock is active.")
        .defaultValue(-2.0)
        .range(-45.0, 45.0)
        .sliderRange(-20.0, 20.0)
        .visible(() -> flightMode.get() == ElytraFlightModes.Firework && fireworkPitchLock.get())
        .build()
    );

    // Takeoff & Safety (RusherHack style)

    public final Setting<Boolean> autoTakeOff = sgTakeoff.add(new BoolSetting.Builder()
        .name("auto-take-off")
        .description("Automatically deploys your Elytra when holding jump.")
        .defaultValue(true)
        .visible(() -> flightMode.get() != ElytraFlightModes.Pitch40 && flightMode.get() != ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Boolean> takeoffDescending = sgTakeoff.add(new BoolSetting.Builder()
        .name("takeoff-descending")
        .description("Waits until you begin descending before sending START_FALL_FLYING (more reliable on Grim/2b2t).")
        .defaultValue(true)
        .visible(() -> autoTakeOff.get() && flightMode.get() != ElytraFlightModes.Pitch40 && flightMode.get() != ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Double> takeoffTimer = sgTakeoff.add(new DoubleSetting.Builder()
        .name("takeoff-timer")
        .description("Temporarily slows client timer while deploying your Elytra (1.0 = disabled).")
        .defaultValue(1.0)
        .range(0.2, 1.0)
        .sliderRange(0.3, 1.0)
        .decimalPlaces(2)
        .visible(() -> autoTakeOff.get() && flightMode.get() != ElytraFlightModes.Pitch40 && flightMode.get() != ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Boolean> autoRedeploy = sgTakeoff.add(new BoolSetting.Builder()
        .name("auto-redeploy")
        .description("Automatically re-deploys your Elytra if flight is interrupted mid-air.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> pauseInLiquids = sgTakeoff.add(new BoolSetting.Builder()
        .name("pause-in-liquids")
        .description("Pauses Elytra flight manipulation when submerged in water or lava.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> stopInWater = sgTakeoff.add(new BoolSetting.Builder()
        .name("stop-in-water")
        .description("Stops gliding when entering water.")
        .defaultValue(true)
        .visible(() -> flightMode.get() != ElytraFlightModes.Bounce)
        .build()
    );

    public final Setting<Boolean> dontGoIntoUnloadedChunks = sgTakeoff.add(new BoolSetting.Builder()
        .name("no-unloaded-chunks")
        .description("Stops you from flying into unloaded chunks.")
        .defaultValue(true)
        .build()
    );

    // Inventory

    public final Setting<Boolean> replace = sgInventory.add(new BoolSetting.Builder()
        .name("elytra-replace")
        .description("Replaces a low-durability Elytra with the healthiest spare Elytra in your inventory.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Integer> replaceDurability = sgInventory.add(new IntSetting.Builder()
        .name("replace-durability")
        .description("The remaining durability threshold your Elytra will be replaced at.")
        .defaultValue(10)
        .sliderRange(1, 100)
        .visible(replace::get)
        .build()
    );

    public final Setting<ChestSwapMode> chestSwap = sgInventory.add(new EnumSetting.Builder<ChestSwapMode>()
        .name("chest-swap")
        .description("Enables ChestSwap when toggling this module.")
        .defaultValue(ChestSwapMode.Never)
        .build()
    );

    public final Setting<Boolean> autoReplenish = sgInventory.add(new BoolSetting.Builder()
        .name("replenish-fireworks")
        .description("Moves fireworks into a selected hotbar slot.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Integer> replenishSlot = sgInventory.add(new IntSetting.Builder()
        .name("replenish-slot")
        .description("The hotbar slot (1-9) used to replenish fireworks.")
        .defaultValue(9)
        .range(1, 9)
        .sliderRange(1, 9)
        .visible(() -> autoReplenish.get() || (flightMode.get() == ElytraFlightModes.Firework && fireworkInventory.get()))
        .build()
    );

    // Autopilot

    public final Setting<Boolean> autoPilot = sgAutopilot.add(new BoolSetting.Builder()
        .name("auto-pilot")
        .description("Moves forward automatically while flying.")
        .defaultValue(false)
        .visible(this::isDirectControlMode)
        .build()
    );

    public final Setting<Boolean> useFireworks = sgAutopilot.add(new BoolSetting.Builder()
        .name("use-fireworks")
        .description("Uses firework rockets on a timer while autopilot is active.")
        .defaultValue(false)
        .visible(() -> autoPilot.get() && isDirectControlMode())
        .build()
    );

    public final Setting<Double> autoPilotFireworkDelay = sgAutopilot.add(new DoubleSetting.Builder()
        .name("firework-delay")
        .description("Delay in seconds between autopilot fireworks.")
        .min(1)
        .defaultValue(8)
        .sliderMax(20)
        .visible(() -> useFireworks.get() && isDirectControlMode())
        .build()
    );

    public final Setting<Double> autoPilotMinimumHeight = sgAutopilot.add(new DoubleSetting.Builder()
        .name("minimum-height")
        .description("Minimum safe altitude for autopilot and Firework mode.")
        .defaultValue(120)
        .min(-128)
        .sliderMax(320)
        .visible(() -> (autoPilot.get() && isDirectControlMode()) || flightMode.get() == ElytraFlightModes.Firework)
        .build()
    );

    private ElytraFlightMode currentMode = new Control();
    private boolean lastMovementIncludedPosition = true;
    private Vec3 prevClientVelocity = Vec3.ZERO;
    private long lastFireworkUseMs = 0L;
    private double lastFireworkDurationSec = -1.0;
    private boolean fireworkActive = false;

    public ElytraFly() {
        super(Categories.Movement, "elytra", "RusherHack & Lambda-style ElytraFly (Control, GrimControl, Firework, Bounce, Pitch40, Packet, Vanilla).", "elytra-fly");
    }

    public boolean hasActiveFirework() {
        return fireworkActive;
    }

    public boolean withinFireworkTimeframe() {
        if (lastFireworkDurationSec <= 0.0) return false;
        double elapsedSec = (System.currentTimeMillis() - lastFireworkUseMs) / 1000.0;
        return elapsedSec < Math.max(0.0, lastFireworkDurationSec - fireworkSafetyMargin.get());
    }

    public Vec3 getFireworkTargetVelocity(float rotPitch, float rotYaw) {
        Vec3 vec = Vec3.directionFromRotation(rotPitch, rotYaw);
        double mult = rocketSpeed.get();
        double d = 1.5 * mult;
        double e = 0.1 * mult;
        return vec.scale(d + e * 2.0);
    }

    private boolean isEntityRocketActive() {
        if (mc.level == null || mc.player == null) return false;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity fw && fw.isAlive()
                && (fw.getOwner() == mc.player || fw.distanceToSqr(mc.player) < 6.25)) {
                return true;
            }
        }
        return false;
    }

    private Vec3 limitGrimSpeed(Vec3 velocity) {
        double maxSpeed = 1.7 * rocketSpeed.get() + maxGrimBoost.get();
        double length = velocity.length();
        if (length <= maxSpeed || length <= 1e-9) return velocity;
        return velocity.scale(maxSpeed / length);
    }

    private boolean isDirectControlMode() {
        ElytraFlightModes m = flightMode.get();
        return m == ElytraFlightModes.Vanilla || m == ElytraFlightModes.Control || m == ElytraFlightModes.Packet;
    }

    @Override
    public void onActivate() {
        prevClientVelocity = Vec3.ZERO;
        lastMovementIncludedPosition = true;
        fireworkActive = false;
        lastFireworkDurationSec = -1.0;
        currentMode.onActivate();
        if (mc.player != null && (chestSwap.get() == ChestSwapMode.Always || chestSwap.get() == ChestSwapMode.WaitForGround)
            && mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() != Items.ELYTRA && isActive()) {
            Modules.get().get(ChestSwap.class).swap();
        }
    }

    @Override
    public void onDeactivate() {
        if (autoPilot.get()) mc.options.keyUp.setDown(false);

        Timer timer = Modules.get().get(Timer.class);
        if (timer != null) timer.setOverride(Timer.OFF);

        if (mc.player != null) {
            if (chestSwap.get() == ChestSwapMode.Always && mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA) {
                Modules.get().get(ChestSwap.class).swap();
            } else if (chestSwap.get() == ChestSwapMode.WaitForGround) {
                enableGroundListener();
            }

            if (mc.player.isFallFlying() && instaDrop.get()) {
                enableInstaDropListener();
            }
        }

        currentMode.onDeactivate();
    }

    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (mc.player == null || mc.level == null) return;
        if (!(mc.player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER))) return;

        if (pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isInLava())) {
            currentMode.clearTakeoffTimer();
            if (mc.player.isFallFlying() && mc.player.isInWater() && stopInWater.get()) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            }
            return;
        }

        currentMode.autoTakeoff();

        boolean managedPhysics = flightMode.get() != ElytraFlightModes.Bounce
            && flightMode.get() != ElytraFlightModes.Firework
            && flightMode.get() != ElytraFlightModes.GrimControl;

        if (mc.player.isFallFlying()) {
            if (managedPhysics) {
                currentMode.velX = 0;
                currentMode.velY = event.movement.y;
                currentMode.velZ = 0;
                currentMode.forward = Vec3.directionFromRotation(0, mc.player.getYRot()).scale(0.1);
                currentMode.right = Vec3.directionFromRotation(0, mc.player.getYRot() + 90).scale(0.1);

                if (mc.player.isInWater() && stopInWater.get()) {
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                    return;
                }

                currentMode.handleFallMultiplier();
                currentMode.handleAutopilot();

                currentMode.handleAcceleration();
                currentMode.handleHorizontalSpeed(event);
                currentMode.handleVerticalSpeed(event);
            } else {
                currentMode.velX = event.movement.x;
                currentMode.velY = event.movement.y;
                currentMode.velZ = event.movement.z;
            }

            int chunkX = (int) ((mc.player.getX() + currentMode.velX) / 16);
            int chunkZ = (int) ((mc.player.getZ() + currentMode.velZ) / 16);
            if (dontGoIntoUnloadedChunks.get()) {
                if (mc.level.getChunkSource().hasChunk(chunkX, chunkZ)) {
                    if (managedPhysics)
                        ((IVec3) event.movement).meteor$set(currentMode.velX, currentMode.velY, currentMode.velZ);
                } else {
                    currentMode.zeroAcceleration();
                    ((IVec3) event.movement).meteor$set(0, currentMode.velY, 0);
                }
            } else if (managedPhysics) {
                ((IVec3) event.movement).meteor$set(currentMode.velX, currentMode.velY, currentMode.velZ);
            }

            if (managedPhysics) currentMode.onPlayerMove();
        } else {
            if (currentMode.lastForwardPressed && managedPhysics) {
                mc.options.keyUp.setDown(false);
                currentMode.lastForwardPressed = false;
            }
        }

        if (noCrash.get() && mc.player.isFallFlying() && isDirectControlMode()) {
            Vec3 delta = mc.player.getDeltaMovement();
            if (delta.horizontalDistanceSqr() > 1e-6) {
                Vec3 lookAheadPos = mc.player.position().add(delta.normalize().scale(crashLookAhead.get()));
                ClipContext clipContext = new ClipContext(mc.player.position(), new Vec3(lookAheadPos.x(), mc.player.getY(), lookAheadPos.z()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player);
                BlockHitResult hitResult = mc.level.clip(clipContext);
                if (hitResult != null && hitResult.getType() == HitResult.Type.BLOCK) {
                    ((IVec3) event.movement).meteor$set(0, currentMode.velY, 0);
                }
            }
        }

        if (autoHover.get() && mc.player.input.keyPresses.shift() && !Modules.get().get(Freecam.class).isActive() && mc.player.isFallFlying() && isDirectControlMode()) {
            BlockState underState = mc.level.getBlockState(mc.player.blockPosition().below());
            Block under = underState.getBlock();
            BlockState under2State = mc.level.getBlockState(mc.player.blockPosition().below().below());
            Block under2 = under2State.getBlock();

            final boolean underCollidable = ((BlockBehaviourAccessor) under).meteor$isHasCollision() || !underState.getFluidState().isEmpty();
            final boolean under2Collidable = ((BlockBehaviourAccessor) under2).meteor$isHasCollision() || !under2State.getFluidState().isEmpty();

            if (!underCollidable && under2Collidable) {
                ((IVec3) event.movement).meteor$set(event.movement.x, -0.1f, event.movement.z);
                mc.player.setXRot(Mth.clamp(mc.player.getXRot(0), -50.f, 20.f));
            }

            if (underCollidable) {
                ((IVec3) event.movement).meteor$set(event.movement.x, -0.03f, event.movement.z);
                mc.player.setXRot(Mth.clamp(mc.player.getXRot(0), -50.f, 20.f));

                if (mc.player.position().y <= mc.player.blockPosition().below().getY() + 1.34f) {
                    ((IVec3) event.movement).meteor$set(event.movement.x, 0, event.movement.z);
                    mc.player.setShiftKeyDown(false);
                }
            }
        }
    }

    public boolean canPacketEfly() {
        return isActive() && flightMode.get() == ElytraFlightModes.Packet && mc.player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER) && !mc.player.onGround();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        currentMode.onTick();
    }

    @EventHandler
    private void onPreTick(TickEvent.Pre event) {
        if (mc.player != null) {
            if (!mc.player.isFallFlying()) {
                fireworkActive = false;
            } else {
                if (!withinFireworkTimeframe()) fireworkActive = false;
                fireworkActive = fireworkActive || isEntityRocketActive();
            }
        }

        currentMode.onPreTick();

        // Lambda GrimFireworkBox rocket boost
        if (mc.player != null
            && rocketBoostMode.get() == RocketBoostMode.Grim
            && mc.player.isFallFlying()
            && fireworkActive
            && !currentMode.isPausingMovement()) {
            float pitch = Rotations.rotating ? Rotations.serverPitch : mc.player.getXRot();
            float yaw = Rotations.rotating ? Rotations.serverYaw : mc.player.getYRot();
            Vec3 aiming = Vec3.directionFromRotation(pitch, yaw);
            double[] bounds = GrimFireworkBox.getFireworkBounds(
                prevClientVelocity,
                aiming,
                lastMovementIncludedPosition,
                GrimFireworkBox.GRIM_ROCKET_BOOST_RESCALE
            );
            if (bounds != null) {
                Vec3 claimed = GrimFireworkBox.farthestPointInBox(bounds, aiming);
                if (claimed != null) {
                    mc.player.setDeltaMovement(limitGrimSpeed(claimed));
                }
            }
        }
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (mc.player != null) {
            if (event.packet instanceof ServerboundUseItemPacket packet) {
                ItemStack stack = mc.player.getItemInHand(packet.getHand());
                if (stack.is(Items.FIREWORK_ROCKET)) {
                    Fireworks fw = stack.get(DataComponents.FIREWORKS);
                    int duration = fw != null ? fw.flightDuration() : 1;
                    lastFireworkUseMs = System.currentTimeMillis();
                    lastFireworkDurationSec = duration * 0.5 + 0.5;
                    fireworkActive = true;
                }
            } else if (event.packet instanceof ServerboundMovePlayerPacket packet) {
                if (packet.hasPosition()) {
                    Vec3 next = new Vec3(
                        packet.getX(mc.player.xo),
                        packet.getY(mc.player.yo),
                        packet.getZ(mc.player.zo)
                    );
                    prevClientVelocity = next.subtract(mc.player.xo, mc.player.yo, mc.player.zo);
                }
                lastMovementIncludedPosition = packet.hasPosition();
            }
        }
        currentMode.onPacketSend(event);
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) currentMode.zeroAcceleration();

        currentMode.onPacketReceive(event);
    }

    private void onModeChanged(ElytraFlightModes mode) {
        if (currentMode != null && isActive()) currentMode.onDeactivate();
        switch (mode) {
            case Vanilla -> currentMode = new Vanilla();
            case Control -> currentMode = new Control();
            case GrimControl -> currentMode = new GrimControl();
            case Firework -> currentMode = new Firework();
            case Packet -> currentMode = new Packet();
            case Pitch40 -> {
                currentMode = new Pitch40();
                autoPilot.set(false);
            }
            case Bounce -> currentMode = new Bounce();
        }
        if (isActive()) currentMode.onActivate();
    }

    // Ground
    private class StaticGroundListener {
        @EventHandler
        private void chestSwapGroundListener(PlayerMoveEvent event) {
            if (mc.player != null && mc.player.onGround()) {
                if (mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA) {
                    Modules.get().get(ChestSwap.class).swap();
                    disableGroundListener();
                }
            }
        }
    }

    private final StaticGroundListener staticGroundListener = new StaticGroundListener();

    protected void enableGroundListener() {
        Psychic.EVENT_BUS.subscribe(staticGroundListener);
    }

    protected void disableGroundListener() {
        Psychic.EVENT_BUS.unsubscribe(staticGroundListener);
    }

    // Drop
    private class StaticInstaDropListener {
        @EventHandler
        private void onInstadropTick(TickEvent.Post event) {
            if (mc.player != null && mc.player.isFallFlying()) {
                mc.player.setDeltaMovement(0, 0, 0);
                mc.player.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
            } else {
                disableInstaDropListener();
            }
        }
    }

    private final StaticInstaDropListener staticInstadropListener = new StaticInstaDropListener();

    protected void enableInstaDropListener() {
        Psychic.EVENT_BUS.subscribe(staticInstadropListener);
    }

    protected void disableInstaDropListener() {
        Psychic.EVENT_BUS.unsubscribe(staticInstadropListener);
    }

    @Override
    public String getInfoString() {
        return currentMode.getHudString();
    }

    public enum ChestSwapMode {
        Always,
        Never,
        WaitForGround
    }

    public enum AutoPilotMode {
        Vanilla,
        Pitch40
    }

    public enum LockMode {
        Smart,
        Simple,
        None
    }

    public enum AscendMode {
        Aim,
        Jump,
        GlideSpeed,
        Off
    }

    public enum FireworkDelayMode {
        Dynamic,
        Static
    }

    public enum HighwayYawLock {
        None,
        Cardinal,
        Highway
    }

    public enum RocketBoostMode {
        Standard,
        Grim
    }

    public enum FlipFlopMode {
        None,
        WithFirework,
        Full;

        public boolean isFlipFlopping(boolean hasFirework) {
            return switch (this) {
                case Full -> true;
                case WithFirework -> hasFirework;
                case None -> false;
            };
        }

        @Override
        public String toString() {
            return this == WithFirework ? "With Firework" : super.toString();
        }
    }
}
