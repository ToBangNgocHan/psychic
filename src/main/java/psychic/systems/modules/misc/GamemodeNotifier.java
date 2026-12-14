/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' GamemodeNotifier.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.level.GameType;
import psychic.events.game.GameLeftEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NotificationManager;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class GamemodeNotifier extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> toastAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("toast-alert")
        .description("Also shows a Psychic toast notification when a player's gamemode changes.")
        .defaultValue(true)
        .build()
    );

    private final Map<UUID, GameType> knownModes = new HashMap<>();

    public GamemodeNotifier() {
        super(Categories.Misc, "gamemode-notifier", "Notifies you whenever any player on the server changes their gamemode.");
    }

    @Override
    public void onActivate() {
        knownModes.clear();
        snapshot();
    }

    @Override
    public void onDeactivate() {
        knownModes.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        knownModes.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.getConnection() == null) return;

        for (PlayerInfo entry : mc.getConnection().getOnlinePlayers()) {
            UUID id = entry.getProfile().id();
            GameType current = entry.getGameMode();
            if (current == null) continue;

            GameType previous = knownModes.put(id, current);
            if (previous != null && previous != current) {
                String name = entry.getProfile().name();
                info("(highlight)%s(default) changed gamemode: %s -> (highlight)%s(default).",
                    name, previous.getName(), current.getName());
                if (toastAlert.get()) {
                    NotificationManager.post("Gamemode", name + " -> " + current.getName(), NotificationManager.Type.INFO, 3500L);
                }
            }
        }
    }

    private void snapshot() {
        if (mc.getConnection() == null) return;
        for (PlayerInfo entry : mc.getConnection().getOnlinePlayers()) {
            if (entry.getGameMode() != null) {
                knownModes.put(entry.getProfile().id(), entry.getGameMode());
            }
        }
    }
}
