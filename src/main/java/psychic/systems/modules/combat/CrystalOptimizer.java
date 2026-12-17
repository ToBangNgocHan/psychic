/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's CrystalOptimizerModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class CrystalOptimizer extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> checkWeakness = sgGeneral.add(new BoolSetting.Builder()
        .name("check-weakness")
        .description("Skips client-side crystal removal if Weakness would prevent breaking with the held item.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> maxRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-range")
        .description("Maximum distance at which attacked crystals are removed client-side.")
        .defaultValue(5.5)
        .range(3.0, 8.0)
        .sliderRange(3.5, 6.5)
        .decimalPlaces(2)
        .build()
    );

    public CrystalOptimizer() {
        super(Categories.Combat, "crystal-opt", "Removes attacked End Crystals client-side immediately for faster placement chains.", "crystal-optimizer", "marlow-crystal");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onAttack(AttackEntityEvent event) {
        if (event.isCancelled() || mc.player == null || mc.level == null) return;
        if (!(event.entity instanceof EndCrystal crystal)) return;
        if (mc.player.distanceTo(crystal) > maxRange.get()) return;

        if (checkWeakness.get() && cannotBreakDueToWeakness()) return;

        crystal.setRemoved(Entity.RemovalReason.KILLED);
        crystal.onClientRemoval();
    }

    private boolean cannotBreakDueToWeakness() {
        MobEffectInstance weakness = mc.player.getEffect(MobEffects.WEAKNESS);
        if (weakness == null) return false;

        MobEffectInstance strength = mc.player.getEffect(MobEffects.STRENGTH);
        if (strength != null && strength.getAmplifier() > weakness.getAmplifier()) return false;

        ItemStack held = mc.player.getMainHandItem();
        return !(held.is(ItemTags.SWORDS) || held.getItem() instanceof AxeItem || held.is(ItemTags.PICKAXES) || held.is(ItemTags.SHOVELS));
    }
}
