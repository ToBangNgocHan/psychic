/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' CoordinateProtector.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import psychic.events.game.SendMessageEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NotificationManager;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CoordinateProtector extends Module {
    // Matches pairs or triplets of 3+ digit numbers separated by spaces or commas (e.g. "-12450 64 8920")
    private static final Pattern COORD_PATTERN = Pattern.compile("(?<!\\d)-?\\d{3,8}(?:[\\s,]+-?\\d{1,8}){1,2}(?!\\d)");

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Action> action = sgGeneral.add(new EnumSetting.Builder<Action>()
        .name("action")
        .description("Whether to block or redact outgoing chat messages that look like coordinates.")
        .defaultValue(Action.Block)
        .build()
    );

    private final Setting<String> replacement = sgGeneral.add(new StringSetting.Builder()
        .name("replacement")
        .description("Replacement text when action is set to Redact.")
        .defaultValue("[REDACTED]")
        .visible(() -> action.get() == Action.Redact)
        .build()
    );

    private final Setting<Boolean> ignoreCommands = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-commands")
        .description("Do not block messages starting with '/'.")
        .defaultValue(true)
        .build()
    );

    public CoordinateProtector() {
        super(Categories.Misc, "coordinate-protector", "Prevents accidentally leaking your coordinates in outgoing chat messages.");
    }

    @EventHandler
    private void onSendMessage(SendMessageEvent event) {
        if (event.message == null || event.message.isEmpty()) return;
        if (ignoreCommands.get() && event.message.startsWith("/")) return;

        Matcher matcher = COORD_PATTERN.matcher(event.message);
        if (!matcher.find()) return;

        if (action.get() == Action.Block) {
            event.cancel();
            warning("Blocked outgoing message containing coordinates.");
            NotificationManager.post("Coord Protector", "Blocked possible coord leak!", NotificationManager.Type.WARNING, 3000L);
        } else {
            event.message = matcher.replaceAll(Matcher.quoteReplacement(replacement.get()));
            info("Redacted coordinates in outgoing chat message.");
        }
    }

    public enum Action {
        Block,
        Redact
    }
}
