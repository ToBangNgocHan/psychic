/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' AutoLeave.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.combat.AntiBot;
import psychic.systems.modules.combat.Teams;
import psychic.utils.player.ChatUtils;

public class AutoLeave extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("How to leave when triggered.")
        .defaultValue(Mode.Command)
        .build()
    );

    private final Setting<String> command = sgGeneral.add(new StringSetting.Builder()
        .name("command")
        .description("Command to execute when Mode is set to Command.")
        .defaultValue("/hub")
        .visible(() -> mode.get() == Mode.Command)
        .build()
    );

    private final Setting<Double> playerRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("player-range")
        .description("Trigger when a non-friend player enters this radius (0 to disable).")
        .defaultValue(16.0)
        .min(0.0)
        .sliderRange(0.0, 64.0)
        .build()
    );

    private final Setting<Double> healthThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("health")
        .description("Trigger when your health drops to or below this value (0 to disable).")
        .defaultValue(6.0)
        .min(0.0)
        .sliderRange(0.0, 20.0)
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Ignore players on your Friends list.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> toggleOff = sgGeneral.add(new BoolSetting.Builder()
        .name("toggle-off")
        .description("Automatically disables AutoLeave after triggering.")
        .defaultValue(true)
        .build()
    );

    public AutoLeave() {
        super(Categories.Misc, "auto-leave", "Automatically disconnects or runs a safe escape command when a player approaches or health is low.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;

        if (healthThreshold.get() > 0 && mc.player.getHealth() + mc.player.getAbsorptionAmount() <= healthThreshold.get()) {
            trigger("Low health (" + String.format("%.1f", mc.player.getHealth()) + ")");
            return;
        }

        double range = playerRange.get();
        if (range > 0) {
            for (Player p : mc.level.players()) {
                if (p == mc.player || AntiBot.isBot(p) || Teams.isTeammate(p)) continue;
                if (ignoreFriends.get() && Friends.get().isFriend(p)) continue;
                if (mc.player.distanceTo(p) <= range) {
                    trigger("Player " + p.getName().getString() + " within " + String.format("%.1fm", range));
                    return;
                }
            }
        }
    }

    private void trigger(String reason) {
        if (mode.get() == Mode.Command) {
            ChatUtils.sendPlayerMsg(command.get());
            info("AutoLeave triggered (%s): sent %s", reason, command.get());
        } else if (mc.getConnection() != null) {
            mc.getConnection().getConnection().disconnect(Component.literal("[Psychic AutoLeave] " + reason));
        }

        if (toggleOff.get()) toggle();
    }

    public enum Mode {
        Command,
        Disconnect
    }
}
