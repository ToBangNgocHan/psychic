/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's GarbageCleanerCommand.
 */

package psychic.commands.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import psychic.commands.Command;

public class GarbageCleanerCommand extends Command {
    public GarbageCleanerCommand() {
        super("gc", "Triggers JVM garbage collection and reports freed memory.", "clean-ram");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            Runtime rt = Runtime.getRuntime();
            long before = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
            System.gc();
            long after = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
            long freed = Math.max(0L, before - after);
            info("GC complete: freed (highlight)%d MB(default) (now %d MB used).", freed, after);
            return SINGLE_SUCCESS;
        });
    }
}
