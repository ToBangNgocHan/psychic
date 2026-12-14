/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's AutoBuff.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SplashPotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;

public class AutoBuff extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> strength = sgGeneral.add(new BoolSetting.Builder()
        .name("strength")
        .description("Throws Strength splash potions when missing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> speed = sgGeneral.add(new BoolSetting.Builder()
        .name("speed")
        .description("Throws Speed splash potions when missing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> fireResistance = sgGeneral.add(new BoolSetting.Builder()
        .name("fire-resistance")
        .description("Throws Fire Resistance splash potions when missing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> regeneration = sgGeneral.add(new BoolSetting.Builder()
        .name("regeneration")
        .description("Throws Regeneration splash potions when missing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> instantHealth = sgGeneral.add(new BoolSetting.Builder()
        .name("instant-health")
        .description("Throws Instant Health splash potions when HP drops below threshold.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> healThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("heal-health")
        .description("HP threshold to trigger Instant Health splash potion.")
        .defaultValue(10.0)
        .range(1.0, 20.0)
        .sliderRange(2.0, 18.0)
        .visible(instantHealth::get)
        .build()
    );

    private final Setting<Boolean> onlyOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-ground")
        .description("Only throws potions while standing on the ground.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> delayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ticks")
        .description("Tick delay between throwing splash potions.")
        .defaultValue(20)
        .min(1)
        .sliderRange(5, 40)
        .build()
    );

    private int cooldown;

    public AutoBuff() {
        super(Categories.Combat, "auto-buff", "Automatically throws splash buff and healing potions at your feet.");
    }

    @Override
    public void onActivate() {
        cooldown = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.gameMode == null) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (onlyOnGround.get() && !mc.player.onGround()) return;

        int slot = findNeededPotionSlot();
        if (slot == -1) return;

        Rotations.rotate(mc.player.getYRot(), 90.0, 50, () -> {
            InvUtils.swap(slot, true);
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            InvUtils.swapBack();
        });

        cooldown = delayTicks.get();
    }

    private int findNeededPotionSlot() {
        double totalHp = mc.player.getHealth() + mc.player.getAbsorptionAmount();

        if (instantHealth.get() && totalHp <= healThreshold.get()) {
            int s = findHotbarSplash(MobEffects.INSTANT_HEALTH);
            if (s != -1) return s;
        }
        if (strength.get() && !mc.player.hasEffect(MobEffects.STRENGTH)) {
            int s = findHotbarSplash(MobEffects.STRENGTH);
            if (s != -1) return s;
        }
        if (speed.get() && !mc.player.hasEffect(MobEffects.SPEED)) {
            int s = findHotbarSplash(MobEffects.SPEED);
            if (s != -1) return s;
        }
        if (fireResistance.get() && !mc.player.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            int s = findHotbarSplash(MobEffects.FIRE_RESISTANCE);
            if (s != -1) return s;
        }
        if (regeneration.get() && !mc.player.hasEffect(MobEffects.REGENERATION)) {
            int s = findHotbarSplash(MobEffects.REGENERATION);
            if (s != -1) return s;
        }
        return -1;
    }

    private int findHotbarSplash(Holder<MobEffect> targetEffect) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof SplashPotionItem)) continue;

            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents == null) continue;

            for (MobEffectInstance inst : contents.getAllEffects()) {
                if (inst.getEffect().equals(targetEffect)) return i;
            }
        }
        return -1;
    }
}
