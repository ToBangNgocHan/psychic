/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), licensed under GPL-3.0-only.
 */

package psychic.utils.misc;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Thread-safe nanosecond work budget tracker for spreading expensive background or tick tasks
 * across ticks without causing frame hitches.
 */
public final class TickWorkBudget {
    private final LongSupplier clock;
    private final AtomicLong budgetNanos = new AtomicLong();
    private final AtomicLong usedNanos = new AtomicLong();

    public TickWorkBudget() {
        this(System::nanoTime);
    }

    public TickWorkBudget(LongSupplier clock) {
        this.clock = clock;
    }

    public void reset(long budgetNanos) {
        this.budgetNanos.set(Math.max(0L, budgetNanos));
        this.usedNanos.set(0L);
    }

    public long now() {
        return clock.getAsLong();
    }

    /**
     * Attempts to reserve up to {@code requestedNanos} from the remaining budget for this tick.
     *
     * @return the granted nanosecond slice, or {@code 0} if the tick budget is exhausted
     */
    public long acquire(long requestedNanos) {
        if (requestedNanos <= 0L) return 0L;

        while (true) {
            long budget = budgetNanos.get();
            long used = usedNanos.get();
            long remaining = budget - used;
            if (remaining <= 0L) return 0L;

            long granted = Math.min(requestedNanos, remaining);
            if (usedNanos.compareAndSet(used, used + granted)) {
                return granted;
            }
        }
    }

    /**
     * Records actual elapsed work time directly against this tick's budget.
     */
    public void record(long elapsedNanos) {
        if (elapsedNanos > 0L) {
            usedNanos.addAndGet(elapsedNanos);
        }
    }

    public long usedNanos() {
        return usedNanos.get();
    }

    public long budgetNanos() {
        return budgetNanos.get();
    }

    public long remainingNanos() {
        return Math.max(0L, budgetNanos.get() - usedNanos.get());
    }

    public boolean hasRemaining() {
        return remainingNanos() > 0L;
    }
}
