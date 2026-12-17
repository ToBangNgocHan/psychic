/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's MaceModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.Utils;
import psychic.utils.misc.TickJitter;
import psychic.utils.player.InvUtils;

public class MaceSmash extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> minFall = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-fall")
        .description("Minimum fall distance (blocks) required before swapping to a Mace for a smash attack.")
        .defaultValue(1.75)
        .range(1.5, 12.0)
        .sliderRange(1.5, 6.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Boolean> preferDensity = sgGeneral.add(new BoolSetting.Builder()
        .name("prefer-density")
        .description("Prefers the hotbar Mace with the highest Density / Breach enchantment level.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Returns to your previous hotbar slot shortly after landing a smash hit.")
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

    private final Setting<Boolean> ignoreFlying = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-elytra")
        .description("Skips mace swap while elytra-gliding (smash attacks do not trigger while fall-flying).")
        .defaultValue(true)
        .build()
    );

    private int previousSlot = -1;
    private int returnTimer;

    public MaceSmash() {
        super(Categories.Combat, "mace", "Automatically swaps to your best Mace when falling onto targets for smash hits.", "mace-smash");
    }

    @Override
    public void onDeactivate() {
        restoreSlot();
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || mc.level == null) return;
        if (!(event.entity instanceof LivingEntity target) || !target.isAlive()) return;
        if (!isSmashReady()) return;

        int maceSlot = findBestMaceSlot();
        if (maceSlot == -1) return;

        int current = mc.player.getInventory().getSelectedSlot();
        if (current != maceSlot) {
            if (swapBack.get() && previousSlot == -1) {
                previousSlot = current;
            }
            InvUtils.swap(maceSlot, false);
        }

        if (swapBack.get() && previousSlot != -1) {
            returnTimer = TickJitter.apply(returnDelay.get());
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) {
            previousSlot = -1;
            returnTimer = 0;
            return;
        }

        if (returnTimer > 0 && --returnTimer == 0) {
            restoreSlot();
        }
    }

    public boolean isSmashReady() {
        if (mc.player == null) return false;
        if (ignoreFlying.get() && mc.player.isFallFlying()) return false;
        if (mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava()) return false;
        return mc.player.fallDistance >= minFall.get() && mc.player.getDeltaMovement().y < -0.05;
    }

    private int findBestMaceSlot() {
        int bestSlot = -1;
        int bestScore = -1;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!stack.is(Items.MACE)) continue;

            int score = 1;
            if (preferDensity.get()) {
                score += Utils.getEnchantmentLevel(stack, Enchantments.DENSITY) * 10;
                score += Utils.getEnchantmentLevel(stack, Enchantments.BREACH) * 8;
                score += Utils.getEnchantmentLevel(stack, Enchantments.WIND_BURST) * 4;
            }

            if (score > bestScore) {
                bestScore = score;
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
