/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's NoJumpDelay.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import psychic.events.world.TickEvent;
import psychic.mixin.LivingEntityAccessor;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class NoJumpDelay extends Module {
    public NoJumpDelay() {
        super(Categories.Player, "no-jump-delay", "Removes the delay between consecutive jumps.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player != null) {
            ((LivingEntityAccessor) mc.player).meteor$setJumpCooldown(0);
        }
    }
}
