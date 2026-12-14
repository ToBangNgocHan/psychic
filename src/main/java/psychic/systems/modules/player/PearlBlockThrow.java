/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's PearlBlockThrow.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import psychic.events.entity.player.InteractBlockEvent;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class PearlBlockThrow extends Module {
    public PearlBlockThrow() {
        super(Categories.Player, "pearl-block-throw", "Allows throwing ender pearls even when aiming directly at interactable blocks.");
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (mc.player == null || mc.gameMode == null) return;

        InteractionHand hand = event.hand;
        if (mc.player.getItemInHand(hand).is(Items.ENDER_PEARL)) {
            event.cancel();
            mc.gameMode.useItem(mc.player, hand);
        }
    }
}
