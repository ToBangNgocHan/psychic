/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's ElytraSwapModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.Keybind;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;

public class ElytraSwap extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> autoElytraOnFall = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-elytra-on-fall")
        .description("Automatically equips an Elytra when falling past the fall threshold.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> fallThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("fall-threshold")
        .description("Fall distance (blocks) before equipping an Elytra.")
        .defaultValue(3.5)
        .range(1.5, 20.0)
        .sliderRange(2.0, 10.0)
        .decimalPlaces(1)
        .visible(autoElytraOnFall::get)
        .build()
    );

    private final Setting<Boolean> autoChestplateOnLand = sgGeneral.add(new BoolSetting.Builder()
        .name("chestplate-on-land")
        .description("Automatically swaps back to your best Chestplate once safely on the ground.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> chestplateOnHurt = sgGeneral.add(new BoolSetting.Builder()
        .name("chestplate-on-hurt")
        .description("Immediately equips your Chestplate if you take damage while grounded.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Keybind> toggleKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("swap-key")
        .description("Optional hotkey to manually toggle between Elytra and Chestplate.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Minimum ticks between automatic armor swaps.")
        .defaultValue(6)
        .range(1, 20)
        .sliderRange(2, 12)
        .build()
    );

    private int cooldown;
    private boolean keyWasDown;

    public ElytraSwap() {
        super(Categories.Player, "elytra-swap", "Smartly swaps between your Elytra and best Chestplate on fall, landing, combat damage, or hotkey.", "smart-chest-swap");
    }

    @Override
    public void onActivate() {
        cooldown = 0;
        keyWasDown = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.gui.screen() != null) return;
        if (cooldown > 0) cooldown--;

        boolean wearingElytra = mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);

        boolean keyDown = toggleKey.get().isSet() && toggleKey.get().isPressed();
        if (keyDown && !keyWasDown && cooldown == 0) {
            if (wearingElytra) equipBestChestplate();
            else equipBestElytra();
            keyWasDown = true;
            return;
        }
        keyWasDown = keyDown;

        if (cooldown > 0) return;

        if (wearingElytra) {
            boolean hurtGrounded = chestplateOnHurt.get() && mc.player.hurtTime > 0 && mc.player.onGround();
            boolean landed = autoChestplateOnLand.get() && mc.player.onGround() && !mc.player.isFallFlying();
            if (hurtGrounded || landed) {
                equipBestChestplate();
            }
        } else {
            boolean falling = autoElytraOnFall.get()
                && !mc.player.onGround()
                && !mc.player.isInWater()
                && !mc.player.isInLava()
                && mc.player.fallDistance >= fallThreshold.get();
            if (falling) {
                equipBestElytra();
            }
        }
    }

    private void equipBestElytra() {
        int bestSlot = -1;
        int bestDurability = -1;

        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!stack.is(Items.ELYTRA)) continue;
            int remaining = stack.getMaxDamage() - stack.getDamageValue();
            if (remaining <= 1) continue;
            if (remaining > bestDurability) {
                bestDurability = remaining;
                bestSlot = i;
            }
        }

        if (bestSlot != -1) {
            InvUtils.move().from(bestSlot).toArmor(2);
            cooldown = cooldownTicks.get();
        }
    }

    private void equipBestChestplate() {
        int bestSlot = -1;
        int bestScore = -1;

        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            int tier = chestplateScore(stack);
            if (tier > bestScore) {
                bestScore = tier;
                bestSlot = i;
            }
        }

        if (bestSlot != -1) {
            InvUtils.move().from(bestSlot).toArmor(2);
            cooldown = cooldownTicks.get();
        }
    }

    private static int chestplateScore(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        if (stack.is(Items.NETHERITE_CHESTPLATE)) return 600;
        if (stack.is(Items.DIAMOND_CHESTPLATE)) return 500;
        if (stack.is(Items.IRON_CHESTPLATE)) return 400;
        if (stack.is(Items.CHAINMAIL_CHESTPLATE)) return 300;
        if (stack.is(Items.GOLDEN_CHESTPLATE)) return 200;
        if (stack.is(Items.LEATHER_CHESTPLATE)) return 100;
        return -1;
    }

    @Override
    public String getInfoString() {
        if (mc.player == null) return null;
        return mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) ? "Elytra" : "Chest";
    }
}
