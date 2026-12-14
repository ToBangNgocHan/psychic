/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's NotificationManager.
 */

package psychic.utils.render;

import meteordevelopment.orbit.EventHandler;
import psychic.Psychic;
import psychic.events.meteor.ActiveModulesChangedEvent;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.entity.CombatTracker;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

public class NotificationManager {
    private static final List<Notification> notifications = new CopyOnWriteArrayList<>();
    private static final Set<Module> lastActive = new HashSet<>();
    private static boolean initialized = false;

    private NotificationManager() {
    }

    public static void init() {
        Psychic.EVENT_BUS.subscribe(NotificationManager.class);
        CombatTracker.addKillListener(player ->
            post("Kill", "Eliminated " + player.getName().getString() + " (Streak: " + CombatTracker.getKillStreak() + ")", Type.KILL)
        );
    }

    public static void post(String title, String message, Type type) {
        post(title, message, type, 2500L);
    }

    public static void post(String title, String message, Type type, long durationMs) {
        if (notifications.size() >= 8) {
            notifications.removeFirst();
        }
        notifications.add(new Notification(title, message, type, System.currentTimeMillis(), durationMs));
    }

    public static List<Notification> getActive() {
        long now = System.currentTimeMillis();
        notifications.removeIf(n -> now - n.createdAt() > n.durationMs());
        return notifications;
    }

    @EventHandler
    private static void onActiveModulesChanged(ActiveModulesChangedEvent event) {
        Modules modules = Modules.get();
        if (modules == null) return;

        Collection<Module> current = modules.getActive();
        if (!initialized) {
            lastActive.addAll(current);
            initialized = true;
            return;
        }

        for (Module m : current) {
            if (!lastActive.contains(m)) {
                post(m.title, "Enabled", Type.ENABLE, 2000L);
            }
        }
        for (Module m : lastActive) {
            if (!current.contains(m)) {
                post(m.title, "Disabled", Type.DISABLE, 2000L);
            }
        }

        lastActive.clear();
        lastActive.addAll(current);
    }

    public enum Type {
        INFO,
        ENABLE,
        DISABLE,
        WARNING,
        KILL
    }

    public record Notification(String title, String message, Type type, long createdAt, long durationMs) {
        public double progress(long now) {
            return Math.max(0.0, Math.min(1.0, (now - createdAt) / (double) durationMs));
        }
    }
}
