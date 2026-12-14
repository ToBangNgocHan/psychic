/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's PlayerAlarms.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import psychic.events.game.GameLeftEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.combat.AntiBot;
import psychic.utils.render.NotificationManager;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class PlayerAlarms extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Do not trigger alarms for players on your Friends list.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> maxDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-distance")
        .description("Maximum distance in blocks to trigger an alarm (0 = entire render distance).")
        .defaultValue(0.0)
        .min(0.0)
        .sliderRange(0.0, 128.0)
        .build()
    );

    private final Setting<Boolean> playSound = sgGeneral.add(new BoolSetting.Builder()
        .name("play-sound")
        .description("Plays a chime sound when a player enters range.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> volume = sgGeneral.add(new DoubleSetting.Builder()
        .name("volume")
        .description("Volume of the alert sound.")
        .defaultValue(1.0)
        .min(0.1)
        .sliderRange(0.1, 2.0)
        .visible(playSound::get)
        .build()
    );

    private final Setting<Boolean> chatAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-alert")
        .description("Prints a chat warning with the player's name and distance.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> toastAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("toast-alert")
        .description("Shows a Psychic toast notification when a player enters range.")
        .defaultValue(true)
        .build()
    );

    private final Set<UUID> activePlayers = new HashSet<>();

    public PlayerAlarms() {
        super(Categories.Misc, "player-alarms", "Plays an alert sound and notification when non-friend players enter visual range.");
    }

    @Override
    public void onDeactivate() {
        activePlayers.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        activePlayers.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;

        Set<UUID> currentlyInRange = new HashSet<>();
        double limit = maxDistance.get();

        for (Player player : mc.level.players()) {
            if (player == mc.player || AntiBot.isBot(player)) continue;
            if (ignoreFriends.get() && Friends.get().isFriend(player)) continue;

            double dist = mc.player.distanceTo(player);
            if (limit > 0 && dist > limit) continue;

            UUID id = player.getUUID();
            currentlyInRange.add(id);

            if (!activePlayers.contains(id)) {
                String name = player.getName().getString();
                if (playSound.get()) {
                    mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), volume.get().floatValue(), 1.35f);
                }
                if (chatAlert.get()) {
                    warning("Player entered range: (highlight)%s(default) (%.1fm away).", name, dist);
                }
                if (toastAlert.get()) {
                    NotificationManager.post("Player Alarm", name + " (" + String.format("%.0fm", dist) + ")", NotificationManager.Type.WARNING, 3500L);
                }
            }
        }

        activePlayers.clear();
        activePlayers.addAll(currentlyInRange);
    }
}
