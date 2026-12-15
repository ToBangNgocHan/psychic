/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's ModuleTimerRange.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.Timer;
import psychic.utils.player.PlayerUtils;

public class TimerRange extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> minRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-range")
        .description("Minimum distance to trigger a timer boost.")
        .defaultValue(3.1)
        .range(1.5, 6.0)
        .sliderRange(2.0, 5.0)
        .build()
    );

    private final Setting<Double> maxRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-range")
        .description("Maximum distance to trigger a timer boost.")
        .defaultValue(5.2)
        .range(2.5, 10.0)
        .sliderRange(3.0, 8.0)
        .build()
    );

    private final Setting<Double> stopRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("stop-range")
        .description("Immediately ends the boost once within this distance of the target.")
        .defaultValue(2.8)
        .range(1.0, 4.5)
        .sliderRange(1.5, 4.0)
        .build()
    );

    private final Setting<Double> boostTimer = sgGeneral.add(new DoubleSetting.Builder()
        .name("boost-timer")
        .description("Timer speed during the burst phase.")
        .defaultValue(2.2)
        .range(1.1, 5.0)
        .sliderRange(1.2, 4.0)
        .build()
    );

    private final Setting<Integer> boostTicks = sgGeneral.add(new IntSetting.Builder()
        .name("boost-ticks")
        .description("Maximum ticks to boost per engagement.")
        .defaultValue(4)
        .range(1, 15)
        .sliderRange(1, 10)
        .build()
    );

    private final Setting<Double> balanceTimer = sgGeneral.add(new DoubleSetting.Builder()
        .name("balance-timer")
        .description("Slowdown timer speed afterward to keep anti-cheat tick balance neutral.")
        .defaultValue(0.45)
        .range(0.1, 1.0)
        .sliderRange(0.2, 0.9)
        .build()
    );

    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown-ticks")
        .description("Ticks to wait between TimerRange bursts.")
        .defaultValue(15)
        .range(0, 60)
        .sliderRange(5, 40)
        .build()
    );

    private final Setting<Boolean> onlyMoving = sgGeneral.add(new BoolSetting.Builder()
        .name("only-moving")
        .description("Only boosts while moving forward toward the target.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseOnHurt = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-on-hurt")
        .description("Cancels active boost when you take damage.")
        .defaultValue(true)
        .build()
    );

    private State state = State.Idle;
    private int phaseTicks;
    private int boostedCount;
    private int cooldown;
    private Player currentTarget;

    public TimerRange() {
        super(Categories.Combat, "timer-range", "Dynamically bursts and balances game timer to close combat distance (LiquidBounce style).");
    }

    @Override
    public void onActivate() {
        reset();
    }

    @Override
    public void onDeactivate() {
        reset();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        reset();
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            reset();
            cooldown = Math.max(cooldown, 15);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }

        if (cooldown > 0) cooldown--;

        Timer timer = Modules.get().get(Timer.class);

        switch (state) {
            case Idle -> {
                timer.setOverride(Timer.OFF);
                if (cooldown > 0) return;
                if (pauseOnHurt.get() && mc.player.hurtTime > 0) return;
                if (onlyMoving.get() && !PlayerUtils.isMoving()) return;

                Player target = findTarget();
                if (target != null) {
                    currentTarget = target;
                    state = State.Boosting;
                    phaseTicks = 0;
                    boostedCount = 0;
                    timer.setOverride(boostTimer.get());
                }
            }
            case Boosting -> {
                boostedCount++;
                phaseTicks++;

                boolean abort = currentTarget == null
                    || !currentTarget.isAlive()
                    || (pauseOnHurt.get() && mc.player.hurtTime > 0)
                    || mc.player.distanceTo(currentTarget) <= stopRange.get()
                    || mc.player.distanceTo(currentTarget) > maxRange.get() + 1.5
                    || phaseTicks >= boostTicks.get();

                if (abort) {
                    if (balanceTimer.get() < 0.99 && boostedCount > 0) {
                        // Match extra ticks sent during boost with slowdown ticks to keep average ~1.0x
                        double extraTicks = boostedCount * (boostTimer.get() - 1.0);
                        double deficitPerTick = Math.max(0.05, 1.0 - balanceTimer.get());
                        phaseTicks = Math.max(1, (int) Math.ceil(extraTicks / deficitPerTick));
                        state = State.Balancing;
                        timer.setOverride(balanceTimer.get());
                    } else {
                        finishCycle(timer);
                    }
                } else {
                    timer.setOverride(boostTimer.get());
                }
            }
            case Balancing -> {
                if (--phaseTicks <= 0) {
                    finishCycle(timer);
                } else {
                    timer.setOverride(balanceTimer.get());
                }
            }
        }
    }

    private void finishCycle(Timer timer) {
        timer.setOverride(Timer.OFF);
        state = State.Idle;
        phaseTicks = 0;
        boostedCount = 0;
        currentTarget = null;
        cooldown = cooldownTicks.get();
    }

    private void reset() {
        Timer timer = Modules.get().get(Timer.class);
        if (timer != null) timer.setOverride(Timer.OFF);
        state = State.Idle;
        phaseTicks = 0;
        boostedCount = 0;
        cooldown = 0;
        currentTarget = null;
    }

    private Player findTarget() {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        Vec3 look = Vec3.directionFromRotation(0, mc.player.getYRot());

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isCreative() || player.isSpectator()) continue;
            if (AntiBot.isBot(player) || !Friends.get().shouldAttack(player) || Teams.isTeammate(player)) continue;

            double dist = mc.player.distanceTo(player);
            if (dist < minRange.get() || dist > maxRange.get()) continue;

            if (onlyMoving.get()) {
                Vec3 toTarget = player.position().subtract(mc.player.position()).normalize();
                if (look.dot(new Vec3(toTarget.x, 0, toTarget.z)) < 0.35) continue;
            }

            if (dist < bestDist) {
                bestDist = dist;
                best = player;
            }
        }

        return best;
    }

    @Override
    public String getInfoString() {
        return state == State.Idle ? null : state.name();
    }

    private enum State {
        Idle,
        Boosting,
        Balancing
    }
}
