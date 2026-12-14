/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' PanicCommand.
 */

package psychic.commands.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import psychic.commands.Command;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;

import java.util.ArrayList;
import java.util.List;

public class PanicCommand extends Command {
    public PanicCommand() {
        super("panic", "Immediately disables all active modules.");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            List<Module> active = new ArrayList<>(Modules.get().getActive());
            for (Module m : active) {
                if (m.isActive()) m.toggle();
            }
            info("Disabled (highlight)%d(default) active modules.", active.size());
            return SINGLE_SUCCESS;
        });
    }
}
