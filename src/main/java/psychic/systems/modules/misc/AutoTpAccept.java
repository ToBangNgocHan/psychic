/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's AutoTpAccept.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import psychic.events.game.ReceiveMessageEvent;
import psychic.settings.*;
import psychic.systems.friends.Friend;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.ChatUtils;

import java.util.List;
import java.util.Locale;

public class AutoTpAccept extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> onlyFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("only-friends")
        .description("Only accepts teleport requests from players in your Friends list.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> acceptCommand = sgGeneral.add(new StringSetting.Builder()
        .name("command")
        .description("Command sent to accept teleport requests.")
        .defaultValue("/tpaccept")
        .build()
    );

    private final Setting<List<String>> keywords = sgGeneral.add(new StringListSetting.Builder()
        .name("keywords")
        .description("Chat substrings that indicate an incoming teleport request.")
        .defaultValue(List.of("has requested to teleport", "tpaccept", "wants to teleport"))
        .build()
    );

    private final Setting<Integer> cooldownSeconds = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Minimum seconds between automatic /tpaccept commands.")
        .defaultValue(2)
        .min(0)
        .sliderRange(0, 10)
        .build()
    );

    private long lastAcceptTime;

    public AutoTpAccept() {
        super(Categories.Misc, "tp-accept", "Automatically accepts incoming /tpa teleport requests.", "auto-tp-accept");
    }

    @EventHandler
    private void onReceiveMessage(ReceiveMessageEvent event) {
        if (mc.player == null || event.getMessage() == null) return;

        long now = System.currentTimeMillis();
        if (now - lastAcceptTime < cooldownSeconds.get() * 1000L) return;

        String raw = event.getMessage().getString();
        String lower = raw.toLowerCase(Locale.ROOT);

        boolean matchesKeyword = false;
        for (String kw : keywords.get()) {
            if (!kw.isBlank() && lower.contains(kw.toLowerCase(Locale.ROOT))) {
                matchesKeyword = true;
                break;
            }
        }
        if (!matchesKeyword) return;

        if (onlyFriends.get()) {
            boolean fromFriend = false;
            for (Friend friend : Friends.get()) {
                if (raw.contains(friend.getName())) {
                    fromFriend = true;
                    break;
                }
            }
            if (!fromFriend) return;
        }

        lastAcceptTime = now;
        ChatUtils.sendPlayerMsg(acceptCommand.get(), false);
        info("Automatically accepted teleport request.");
    }
}
