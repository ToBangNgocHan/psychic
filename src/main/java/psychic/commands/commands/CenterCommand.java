/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' CenterCommand.
 */

package psychic.commands.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import psychic.commands.Command;

public class CenterCommand extends Command {
    public CenterCommand() {
        super("center", "Centers your player position on the current block.");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            if (mc.player == null || mc.getConnection() == null) return SINGLE_SUCCESS;

            double x = Math.floor(mc.player.getX()) + 0.5;
            double y = mc.player.getY();
            double z = Math.floor(mc.player.getZ()) + 0.5;

            mc.player.setPos(x, y, z);
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, mc.player.onGround(), mc.player.horizontalCollision));
            info("Centered at (highlight)%.1f, %.1f(default).", x, z);
            return SINGLE_SUCCESS;
        });
    }
}
