/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' ClearChatCommand.
 */

package psychic.commands.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import psychic.commands.Command;

public class ClearChatCommand extends Command {
    public ClearChatCommand() {
        super("clear-chat", "Clears the in-game chat history.", "cc");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            if (mc.gui != null && mc.gui.hud != null && mc.gui.hud.getChat() != null) {
                mc.gui.hud.getChat().clearMessages(false);
            }
            return SINGLE_SUCCESS;
        });
    }
}
