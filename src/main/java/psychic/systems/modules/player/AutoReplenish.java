/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style survival durability swap (saves low-durability tools/weapons)
 * and automatic mid-flight Elytra durability replacement.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.combat.AutoTotem;
import psychic.utils.player.InvUtils;
import psychic.utils.player.SlotUtils;

import java.util.List;

public class AutoReplenish extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSurvival = settings.createGroup("Durability & Elytra");

    private final Setting<Integer> minCount = sgGeneral.add(new IntSetting.Builder()
        .name("min-count")
        .description("Replenish a slot when it reaches this item count.")
        .defaultValue(8)
        .min(1)
        .sliderRange(1, 63)
        .build()
    );

    private final Setting<Integer> tickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("How long in ticks to wait between replenishing your hotbar.")
        .defaultValue(1)
        .min(0)
        .build()
    );

    private final Setting<Boolean> offhand = sgGeneral.add(new BoolSetting.Builder()
        .name("offhand")
        .description("Whether or not to replenish items in your offhand.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> unstackable = sgGeneral.add(new BoolSetting.Builder()
        .name("unstackable")
        .description("Replenish unstackable items.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> sameEnchants = sgGeneral.add(new BoolSetting.Builder()
        .name("same-enchants")
        .description("Only replace unstackables with items that have the same enchants.")
        .defaultValue(true)
        .visible(unstackable::get)
        .build()
    );

    private final Setting<Boolean> searchHotbar = sgGeneral.add(new BoolSetting.Builder()
        .name("search-hotbar")
        .description("Combine stacks in your hotbar/offhand as a last resort.")
        .defaultValue(false)
        .build()
    );

    private final Setting<List<Item>> excludedItems = sgGeneral.add(new ItemListSetting.Builder()
        .name("excluded-items")
        .description("Items that won't be replenished.")
        .build()
    );

    // Durability & Elytra (RusherHack survival safety)

    private final Setting<Boolean> durabilitySwap = sgSurvival.add(new BoolSetting.Builder()
        .name("durability-swap")
        .description("Proactively swaps a nearly broken tool or weapon in your hotbar with a fresher copy from inventory before it breaks.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> minToolDurability = sgSurvival.add(new IntSetting.Builder()
        .name("min-tool-durability")
        .description("Remaining durability threshold to swap out tools/weapons.")
        .defaultValue(8)
        .range(1, 50)
        .sliderRange(2, 25)
        .visible(durabilitySwap::get)
        .build()
    );

    private final Setting<Boolean> elytraRefill = sgSurvival.add(new BoolSetting.Builder()
        .name("elytra-refill")
        .description("Automatically replaces a low-durability equipped Elytra with a fresh Elytra from inventory.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> elytraMinDurability = sgSurvival.add(new IntSetting.Builder()
        .name("elytra-min-durability")
        .description("Remaining durability threshold to auto-swap your equipped Elytra.")
        .defaultValue(12)
        .range(2, 80)
        .sliderRange(4, 40)
        .visible(elytraRefill::get)
        .build()
    );

    private final Setting<Boolean> notifyOnSwap = sgSurvival.add(new BoolSetting.Builder()
        .name("notify-swap")
        .description("Prints a chat notice whenever a low-durability tool or Elytra is swapped.")
        .defaultValue(true)
        .visible(() -> durabilitySwap.get() || elytraRefill.get())
        .build()
    );

    /**
     * Represents the items the player had last tick. Indices 0-8 represent the
     * hotbar from left to right, index 9 represents the player's offhand
     */
    private final ItemStack[] items = new ItemStack[10];
    private boolean prevHadOpenScreen;
    private int tickDelayLeft;

    public AutoReplenish() {
        super(Categories.Player, "refill", "Automatically refills hotbar/offhand stacks, low-durability tools, and worn Elytras.", "auto-replenish");
    }

    @Override
    public void onActivate() {
        fillItems();
        tickDelayLeft = tickDelay.get();
        prevHadOpenScreen = mc.gui.screen() != null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        if (mc.gui.screen() == null && prevHadOpenScreen) {
            fillItems();
        }

        prevHadOpenScreen = mc.gui.screen() != null;
        if (mc.player.containerMenu.getItems().size() != 46 || mc.gui.screen() != null) return;

        if (tickDelayLeft > 0) {
            tickDelayLeft--;
            return;
        }

        // Equipped Elytra mid-flight durability refill
        if (elytraRefill.get() && checkElytraRefill()) {
            tickDelayLeft = Math.max(tickDelay.get(), 4);
            return;
        }

        // Hotbar
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            checkSlot(i, stack);
        }

        // Offhand
        if (offhand.get() && !Modules.get().get(AutoTotem.class).isLocked()) {
            ItemStack stack = mc.player.getOffhandItem();
            checkSlot(9, stack);
        }

        tickDelayLeft = tickDelay.get();
    }

    private boolean checkElytraRefill() {
        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.is(Items.ELYTRA) || !chest.isDamageableItem()) return false;

        int remaining = chest.getMaxDamage() - chest.getDamageValue();
        if (remaining > elytraMinDurability.get()) return false;

        int bestSlot = -1;
        int bestRemaining = remaining;
        for (int i = 0; i < 36; i++) {
            ItemStack candidate = mc.player.getInventory().getItem(i);
            if (!candidate.is(Items.ELYTRA) || !candidate.isDamageableItem()) continue;
            int candRem = candidate.getMaxDamage() - candidate.getDamageValue();
            if (candRem > elytraMinDurability.get() && candRem > bestRemaining) {
                bestRemaining = candRem;
                bestSlot = i;
            }
        }

        if (bestSlot != -1) {
            InvUtils.move().from(bestSlot).toArmor(2);
            if (notifyOnSwap.get()) {
                info("Swapped low-durability Elytra (%d -> %d).", remaining, bestRemaining);
            }
            return true;
        }

        return false;
    }

    private void checkSlot(int slot, ItemStack stack) {
        ItemStack prevStack = items[slot];
        items[slot] = stack.copy();

        if (slot == 9) slot = SlotUtils.OFFHAND;

        if (excludedItems.get().contains(stack.getItem())) return;
        if (excludedItems.get().contains(prevStack.getItem())) return;

        // Proactive durability swap before a tool/weapon breaks
        if (durabilitySwap.get() && !stack.isEmpty() && stack.isDamageableItem() && !stack.is(Items.ELYTRA)) {
            int remaining = stack.getMaxDamage() - stack.getDamageValue();
            if (remaining <= minToolDurability.get()) {
                int freshSlot = findFresherTool(stack, slot, remaining);
                if (freshSlot != -1) {
                    InvUtils.move().from(freshSlot).to(slot);
                    if (notifyOnSwap.get()) {
                        info("Swapped low-durability %s (%d left).", stack.getHoverName().getString(), remaining);
                    }
                    return;
                }
            }
        }

        int fromSlot = -1;

        if (stack.isStackable() && !stack.isEmpty() && stack.getCount() <= minCount.get()) {
            fromSlot = findItem(stack, slot, minCount.get() - stack.getCount() + 1, true);
        }

        if (prevStack.isStackable() && stack.isEmpty() && !prevStack.isEmpty()) {
            fromSlot = findItem(prevStack, slot, minCount.get() - stack.getCount() + 1, false);
        }

        if (unstackable.get() && !prevStack.isStackable() && stack.isEmpty() && !prevStack.isEmpty()) {
            fromSlot = findItem(prevStack, slot, 1, false);
        }

        if (fromSlot == -1) return;
        if (fromSlot == mc.player.getInventory().getSelectedSlot() || fromSlot == SlotUtils.OFFHAND) return;
        if (fromSlot < 9 && fromSlot < slot && slot != mc.player.getInventory().getSelectedSlot() && slot != SlotUtils.OFFHAND)
            return;

        InvUtils.move().from(fromSlot).to(slot);
    }

    private int findFresherTool(ItemStack current, int excludedSlot, int currentRemaining) {
        int bestSlot = -1;
        int bestRemaining = Math.max(currentRemaining, minToolDurability.get());

        for (int i = 35; i >= 9; i--) {
            if (i == excludedSlot) continue;
            ItemStack candidate = mc.player.getInventory().getItem(i);
            if (candidate.getItem() != current.getItem() || !candidate.isDamageableItem()) continue;
            if (sameEnchants.get() && !candidate.getEnchantments().equals(current.getEnchantments())) continue;

            int rem = candidate.getMaxDamage() - candidate.getDamageValue();
            if (rem > bestRemaining) {
                bestRemaining = rem;
                bestSlot = i;
            }
        }

        return bestSlot;
    }

    private int findItem(ItemStack lookForStack, int excludedSlot, int goodEnoughCount, boolean mustCombine) {
        int slot = -1;
        int count = 0;

        for (int i = mc.player.getInventory().getContainerSize() - 2; i >= (searchHotbar.get() ? 0 : 9); i--) {
            if (i == excludedSlot) continue;

            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.getItem() != lookForStack.getItem()) continue;

            if (mustCombine && !ItemStack.isSameItemSameComponents(lookForStack, stack)) continue;
            if (sameEnchants.get() && !stack.getEnchantments().equals(lookForStack.getEnchantments())) continue;

            if (stack.getCount() > count) {
                slot = i;
                count = stack.getCount();

                if (count >= goodEnoughCount) break;
            }
        }

        return slot;
    }

    private void fillItems() {
        for (int i = 0; i < 9; i++) {
            items[i] = mc.player.getInventory().getItem(i).copy();
        }

        items[9] = mc.player.getOffhandItem().copy();
    }
}
