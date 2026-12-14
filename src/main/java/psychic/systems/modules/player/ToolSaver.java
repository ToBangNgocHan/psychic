/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's ToolSaver.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.item.ItemStack;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.entity.player.StartBreakingBlockEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.InvUtils;

public class ToolSaver extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> minDurabilityPercent = sgGeneral.add(new IntSetting.Builder()
        .name("min-durability-percent")
        .description("Durability percentage threshold at which the tool is protected.")
        .defaultValue(10)
        .range(1, 50)
        .sliderRange(1, 50)
        .build()
    );

    private final Setting<Boolean> autoSwap = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-swap")
        .description("Automatically switches to a safe hotbar slot when holding a low-durability item.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> cancelActions = sgGeneral.add(new BoolSetting.Builder()
        .name("cancel-actions")
        .description("Cancels mining and attacking if the held item is below the durability threshold.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> notifyChat = sgGeneral.add(new BoolSetting.Builder()
        .name("notify")
        .description("Sends a chat warning when a tool is saved.")
        .defaultValue(true)
        .build()
    );

    private int lastWarnedSlot = -1;

    public ToolSaver() {
        super(Categories.Player, "tool-saver", "Prevents your tools and weapons from breaking when durability gets low.");
    }

    @Override
    public void onActivate() {
        lastWarnedSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        ItemStack main = mc.player.getMainHandItem();
        if (!isLowDurability(main)) {
            lastWarnedSlot = -1;
            return;
        }

        if (autoSwap.get()) {
            int currentSlot = mc.player.getInventory().getSelectedSlot();
            int safeSlot = findSafeHotbarSlot(currentSlot);
            if (safeSlot != -1) {
                InvUtils.swap(safeSlot, false);
                if (notifyChat.get()) {
                    warning("Saved %s at %d%% durability.", main.getHoverName().getString(), getDurabilityPercent(main));
                }
            }
        }
    }

    @EventHandler
    private void onStartBreaking(StartBreakingBlockEvent event) {
        if (!cancelActions.get() || mc.player == null) return;
        ItemStack main = mc.player.getMainHandItem();
        if (isLowDurability(main)) {
            event.cancel();
            warnOnce(main);
        }
    }

    @EventHandler
    private void onAttackEntity(AttackEntityEvent event) {
        if (!cancelActions.get() || mc.player == null) return;
        ItemStack main = mc.player.getMainHandItem();
        if (isLowDurability(main)) {
            event.cancel();
            warnOnce(main);
        }
    }

    private void warnOnce(ItemStack stack) {
        if (!notifyChat.get()) return;
        int slot = mc.player.getInventory().getSelectedSlot();
        if (slot != lastWarnedSlot) {
            lastWarnedSlot = slot;
            warning("Blocked action: %s is at %d%% durability!", stack.getHoverName().getString(), getDurabilityPercent(stack));
        }
    }

    private boolean isLowDurability(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) return false;
        return getDurabilityPercent(stack) <= minDurabilityPercent.get();
    }

    private int getDurabilityPercent(ItemStack stack) {
        int remaining = stack.getMaxDamage() - stack.getDamageValue();
        return (int) Math.ceil((remaining * 100.0) / stack.getMaxDamage());
    }

    private int findSafeHotbarSlot(int excludeSlot) {
        for (int i = 0; i < 9; i++) {
            if (i == excludeSlot) continue;
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty() || !isLowDurability(stack)) return i;
        }
        return -1;
    }
}
