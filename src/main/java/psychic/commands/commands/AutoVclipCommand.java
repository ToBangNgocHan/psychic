/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's AutoVclipCommand.
 */

package psychic.commands.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import psychic.commands.Command;

public class AutoVclipCommand extends Command {
    public AutoVclipCommand() {
        super("auto-vclip", "Automatically clips up or down to the nearest safe 2-block air pocket.", "avclip");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("up").executes(context -> clip(true)));
        builder.then(literal("down").executes(context -> clip(false)));
    }

    private int clip(boolean up) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return SINGLE_SUCCESS;

        BlockPos start = mc.player.blockPosition();
        int step = up ? 1 : -1;
        int minY = mc.level.getMinY() + 1;
        int maxY = mc.level.getMaxY() - 2;

        for (int dy = 2; dy <= 100; dy++) {
            int targetY = start.getY() + dy * step;
            if (targetY < minY || targetY > maxY) break;

            BlockPos feet = new BlockPos(start.getX(), targetY, start.getZ());
            BlockPos head = feet.above();
            BlockPos floor = feet.below();

            if (isPassable(feet) && isPassable(head) && !isPassable(floor)) {
                double delta = targetY - mc.player.getY();
                int packets = Math.min(20, Math.max(1, (int) Math.ceil(Math.abs(delta) / 10.0)));
                for (int i = 0; i < packets - 1; i++) {
                    mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
                }
                mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(mc.player.getX(), targetY, mc.player.getZ(), true, mc.player.horizontalCollision));
                mc.player.setPos(mc.player.getX(), targetY, mc.player.getZ());
                info("AutoVClipped %s to Y=(highlight)%d(default).", up ? "up" : "down", targetY);
                return SINGLE_SUCCESS;
            }
        }

        error("No safe 2-block air pocket found %s within 100 blocks.", up ? "above" : "below");
        return SINGLE_SUCCESS;
    }

    private boolean isPassable(BlockPos pos) {
        return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
    }
}
