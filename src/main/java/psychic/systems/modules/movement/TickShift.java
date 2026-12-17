/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's TickShift module.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import psychic.events.game.GameLeftEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.Timer;
import psychic.utils.player.PlayerUtils;

public class TickShift extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> maxTicks = sgGeneral.add(new IntSetting.Builder()
        .name("ticks")
        .description("Maximum movement ticks to bank while standing still.")
        .defaultValue(20)
        .range(4, 60)
        .sliderRange(8, 40)
        .build()
    );

    private final Setting<Double> boostTimer = sgGeneral.add(new DoubleSetting.Builder()
        .name("timer")
        .description("Timer multiplier applied while discharging banked ticks.")
        .defaultValue(2.0)
        .range(1.1, 5.0)
        .sliderRange(1.2, 3.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Integer> chargeInterval = sgGeneral.add(new IntSetting.Builder()
        .name("charge-interval")
        .description("Idle ticks required per 1 banked movement tick (higher = safer on strict servers).")
        .defaultValue(2)
        .range(1, 5)
        .sliderRange(1, 4)
        .build()
    );

    private final Setting<Boolean> onlyOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-ground")
        .description("Only charges banked ticks while standing on the ground.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-disable")
        .description("Automatically disables once banked ticks are fully discharged.")
        .defaultValue(false)
        .build()
    );

    private int bankedTicks;
    private int idleCounter;
    private boolean boosting;

    public TickShift() {
        super(Categories.Movement, "tick-shift", "Banks movement ticks while standing still and releases a short burst of speed when moving.", "tshift");
    }

    @Override
    public void onActivate() {
        bankedTicks = 0;
        idleCounter = 0;
        boosting = false;
    }

    @Override
    public void onDeactivate() {
        resetTimer();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        bankedTicks = 0;
        idleCounter = 0;
        resetTimer();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) {
            resetTimer();
            return;
        }

        boolean moving = PlayerUtils.isMoving() || Math.abs(mc.player.getDeltaMovement().y) > 0.08;

        if (!moving) {
            resetTimer();
            if (!onlyOnGround.get() || mc.player.onGround()) {
                idleCounter++;
                if (idleCounter >= chargeInterval.get()) {
                    idleCounter = 0;
                    if (bankedTicks < maxTicks.get()) bankedTicks++;
                }
            }
            return;
        }

        idleCounter = 0;
        if (bankedTicks > 0) {
            Timer timer = Modules.get().get(Timer.class);
            if (timer != null) {
                timer.setOverride(boostTimer.get());
                boosting = true;
            }
            bankedTicks--;
            if (bankedTicks <= 0) {
                resetTimer();
                if (autoDisable.get()) toggle();
            }
        } else {
            resetTimer();
        }
    }

    private void resetTimer() {
        if (boosting) {
            Timer timer = Modules.get().get(Timer.class);
            if (timer != null) timer.setOverride(Timer.OFF);
            boosting = false;
        }
    }

    @Override
    public String getInfoString() {
        return bankedTicks + "/" + maxTicks.get();
    }
}
