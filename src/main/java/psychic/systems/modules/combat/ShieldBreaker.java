/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's ShieldBreakerModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.DamageUtils;
import psychic.utils.misc.TickJitter;
import psychic.utils.player.InvUtils;

public class ShieldBreaker extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> autoBreak = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-break")
        .description("Automatically swings with an axe when your crosshair hovers over a shielding player.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Maximum reach for auto-break.")
        .defaultValue(3.1)
        .range(2.0, 5.0)
        .sliderRange(2.5, 4.0)
        .decimalPlaces(2)
        .visible(autoBreak::get)
        .build()
    );

    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Minimum ticks between automatic shield-break attempts.")
        .defaultValue(8)
        .range(2, 30)
        .sliderRange(4, 20)
        .visible(autoBreak::get)
        .build()
    );

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Restores your previous hotbar slot after breaking the shield.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> returnDelay = sgGeneral.add(new IntSetting.Builder()
        .name("return-delay")
        .description("Ticks to wait before returning to the previous weapon slot.")
        .defaultValue(2)
        .range(1, 10)
        .sliderRange(1, 6)
        .visible(swapBack::get)
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Never break shields of friends.")
        .defaultValue(true)
        .build()
    );

    private int previousSlot = -1;
    private int returnTimer;
    private int autoCooldown;

    public ShieldBreaker() {
        super(Categories.Combat, "shield-break", "Swaps to your best axe to disable blocking opponents' shields.", "shield-breaker", "axe-swap");
    }

    @Override
    public void onActivate() {
        previousSlot = -1;
        returnTimer = 0;
        autoCooldown = 0;
    }

    @Override
    public void onDeactivate() {
        restoreSlot();
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || mc.level == null) return;
        if (!(event.entity instanceof Player target)) return;
        if (!isBlockingShield(target)) return;
        if (ignoreFriends.get() && !Friends.get().shouldAttack(target)) return;

        int axeSlot = findBestAxe(target);
        if (axeSlot == -1) return;

        swapToAxe(axeSlot);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            previousSlot = -1;
            returnTimer = 0;
            return;
        }

        if (returnTimer > 0 && --returnTimer == 0) {
            restoreSlot();
        }
        if (autoCooldown > 0) autoCooldown--;

        if (!autoBreak.get() || autoCooldown > 0) return;
        if (mc.player.isUsingItem()) return;
        if (!(mc.hitResult instanceof EntityHitResult ehr)) return;
        if (!(ehr.getEntity() instanceof Player target)) return;
        if (!isBlockingShield(target)) return;
        if (ignoreFriends.get() && !Friends.get().shouldAttack(target)) return;
        if (mc.player.distanceTo(target) > range.get()) return;

        int axeSlot = findBestAxe(target);
        if (axeSlot == -1) return;

        swapToAxe(axeSlot);
        mc.gameMode.attack(mc.player, target);
        mc.player.swing(InteractionHand.MAIN_HAND);
        autoCooldown = TickJitter.apply(cooldownTicks.get());
    }

    private void swapToAxe(int axeSlot) {
        int current = mc.player.getInventory().getSelectedSlot();
        if (current != axeSlot) {
            if (swapBack.get() && previousSlot == -1) {
                previousSlot = current;
            }
            InvUtils.swap(axeSlot, false);
        }
        if (swapBack.get() && previousSlot != -1) {
            returnTimer = TickJitter.apply(returnDelay.get());
        }
    }

    private boolean isBlockingShield(Player target) {
        if (!target.isAlive() || !target.isUsingItem()) return false;
        return target.getUseItem().is(Items.SHIELD);
    }

    private int findBestAxe(LivingEntity target) {
        int bestSlot = -1;
        double bestDamage = -1.0;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!(stack.getItem() instanceof AxeItem)) continue;

            double dmg = DamageUtils.getAttackDamage(mc.player, target, stack);
            if (dmg > bestDamage) {
                bestDamage = dmg;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private void restoreSlot() {
        if (previousSlot >= 0 && previousSlot < 9 && mc.player != null) {
            InvUtils.swap(previousSlot, false);
        }
        previousSlot = -1;
        returnTimer = 0;
    }
}
