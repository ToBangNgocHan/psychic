/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's AutoEZ.
 */

package psychic.systems.modules.misc;

import net.minecraft.world.entity.player.Player;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.CombatTracker;
import psychic.utils.player.ChatUtils;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class AutoEZ extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<List<String>> messages = sgGeneral.add(new StringListSetting.Builder()
        .name("messages")
        .description("Messages to send on kill. Placeholders: {player}, {streak}.")
        .defaultValue(List.of(
            "GG {player}!",
            "Good fight {player}! Streak: {streak}",
            "Psychic on top! GG {player}"
        ))
        .build()
    );

    private final Setting<Integer> cooldownSeconds = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Minimum seconds between sending kill messages.")
        .defaultValue(3)
        .min(0)
        .sliderRange(0, 15)
        .build()
    );

    private long lastSentTime;

    public AutoEZ() {
        super(Categories.Misc, "auto-ez", "Automatically sends a chat message when you kill a player.");
        CombatTracker.addKillListener(this::onPlayerKilled);
    }

    private void onPlayerKilled(Player target) {
        if (!isActive() || mc.player == null) return;
        List<String> list = messages.get();
        if (list.isEmpty()) return;

        long now = System.currentTimeMillis();
        if (now - lastSentTime < cooldownSeconds.get() * 1000L) return;
        lastSentTime = now;

        String template = list.get(ThreadLocalRandom.current().nextInt(list.size()));
        String msg = template
            .replace("{player}", target.getName().getString())
            .replace("{streak}", String.valueOf(CombatTracker.getKillStreak()));

        ChatUtils.sendPlayerMsg(msg);
    }
}
