/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), licensed under GPL-3.0-only.
 */

package psychic.utils.misc;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import psychic.Psychic;
import psychic.events.world.TickEvent;
import psychic.systems.config.Config;

/**
 * Global per-tick work budget shared across chunk scanners and mesh rebuilders
 * so heavy background or geometry work does not stall the render thread.
 */
public final class PerformanceBudget {
    private static final long DEFAULT_BUDGET_NANOS = 2_000_000L; // 2.0 ms per tick
    private static final TickWorkBudget BUDGET = new TickWorkBudget();

    private static volatile long lastTickNanos;

    private PerformanceBudget() {
    }

    public static void init() {
        BUDGET.reset(DEFAULT_BUDGET_NANOS);
        Psychic.EVENT_BUS.subscribe(PerformanceBudget.class);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private static void onTickPre(TickEvent.Pre event) {
        beginTick();
    }

    public static void beginTick() {
        lastTickNanos = BUDGET.usedNanos();

        long budgetNanos = DEFAULT_BUDGET_NANOS;
        Config cfg = Config.get();
        if (cfg != null) {
            budgetNanos = Math.max(250_000L, Math.round(cfg.tickWorkBudgetMs.get() * 1_000_000.0));
        }
        BUDGET.reset(budgetNanos);
    }

    public static long acquire(long requestedNanos) {
        return BUDGET.acquire(requestedNanos);
    }

    public static void record(long elapsedNanos) {
        BUDGET.record(elapsedNanos);
    }

    public static boolean hasRemaining() {
        return BUDGET.hasRemaining();
    }

    public static long remainingNanos() {
        return BUDGET.remainingNanos();
    }

    public static long lastTickNanos() {
        return lastTickNanos;
    }

    public static double lastTickMs() {
        return lastTickNanos / 1_000_000.0;
    }
}
