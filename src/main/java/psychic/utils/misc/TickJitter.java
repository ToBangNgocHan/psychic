/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's TickJitter & HumanInventoryTiming (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.utils.misc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Shared humanization helper for adding subtle, natural variance to tick delays.
 */
public final class TickJitter {
    private TickJitter() {
    }

    /**
     * Applies a small triangular-distributed jitter around {@code baseTicks}.
     * Returns {@code baseTicks} unchanged when {@code baseTicks <= 0}.
     */
    public static int apply(int baseTicks) {
        if (baseTicks <= 0) return 0;
        if (baseTicks == 1) return ThreadLocalRandom.current().nextInt(100) < 20 ? 2 : 1;

        int spread = Math.max(1, baseTicks / 4);
        return apply(baseTicks, spread);
    }

    /**
     * Applies symmetric jitter within {@code [-maxDelta, +maxDelta]} clamped to {@code >= 1}.
     */
    public static int apply(int baseTicks, int maxDelta) {
        if (baseTicks <= 0) return 0;
        if (maxDelta <= 0) return baseTicks;

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        // Triangular distribution biased towards baseTicks (feels more human than uniform)
        double tri = (rng.nextDouble() - rng.nextDouble()) * maxDelta;
        return Math.max(1, baseTicks + (int) Math.round(tri));
    }

    /**
     * Humanized delay (ticks) after opening a container before clicking.
     */
    public static int openGuiDelayTicks() {
        return ThreadLocalRandom.current().nextInt(2, 5);
    }

    /**
     * Humanized delay (ticks) after finishing container clicks before closing.
     */
    public static int closeGuiDelayTicks() {
        return ThreadLocalRandom.current().nextInt(1, 4);
    }
}
