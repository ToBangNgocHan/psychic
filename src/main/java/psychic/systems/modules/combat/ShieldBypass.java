/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' ShieldBypass.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;

public class ShieldBypass extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Swaps back to your previous hotbar slot after disabling the shield.")
        .defaultValue(true)
        .build()
    );

    public ShieldBypass() {
        super(Categories.Combat, "shield-bypass", "Automatically swaps to an axe when attacking a player who is blocking with a shield.");
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || !(event.entity instanceof Player target)) return;
        if (!target.isBlocking()) return;
        if (mc.player.getMainHandItem().is(ItemTags.AXES)) return;

        FindItemResult axe = InvUtils.findInHotbar(stack -> stack.is(ItemTags.AXES));
        if (!axe.found()) return;

        InvUtils.swap(axe.slot(), swapBack.get());
        if (swapBack.get()) {
            // Schedule swap-back on next tick via attack completion
            mc.execute(InvUtils::swapBack);
        }
    }
}
