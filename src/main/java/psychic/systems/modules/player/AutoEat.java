/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style survival features: finish-eating, full-hotbar smart swap,
 * emergency Golden Apple / fire-damage eating, work-module pause, and Elytra/GUI guards.
 */

package psychic.systems.modules.player;

import it.unimi.dsi.fastutil.booleans.BooleanBinaryOperator;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.events.entity.player.ItemUseCrosshairTargetEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.combat.AnchorAura;
import psychic.systems.modules.combat.BedAura;
import psychic.systems.modules.combat.CrystalAura;
import psychic.systems.modules.combat.KillAura;
import psychic.systems.modules.world.AutoFarm;
import psychic.systems.modules.world.Nuker;
import psychic.systems.modules.world.VeinMiner;
import psychic.utils.Utils;
import psychic.utils.player.InvUtils;
import psychic.utils.player.SlotUtils;

import java.util.List;

public class AutoEat extends Module {
    @SuppressWarnings("unchecked")
    private static final Class<? extends Module>[] AURAS = new Class[]{KillAura.class, CrystalAura.class, AnchorAura.class, BedAura.class};
    @SuppressWarnings("unchecked")
    private static final Class<? extends Module>[] WORK_MODULES = new Class[]{AutoFarm.class, Nuker.class, VeinMiner.class};

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgThreshold = settings.createGroup("Threshold");
    private final SettingGroup sgEmergency = settings.createGroup("Emergency");

    // General
    public final Setting<List<Item>> blacklist = sgGeneral.add(new ItemListSetting.Builder()
        .name("blacklist")
        .description("Which items to not eat.")
        .defaultValue(
            Items.ENCHANTED_GOLDEN_APPLE,
            Items.GOLDEN_APPLE,
            Items.CHORUS_FRUIT,
            Items.POISONOUS_POTATO,
            Items.PUFFERFISH,
            Items.CHICKEN,
            Items.ROTTEN_FLESH,
            Items.SPIDER_EYE,
            Items.SUSPICIOUS_STEW
        )
        .filter(Utils::isFood)
        .bypassFilterWhenSavingAndLoading()
        .build()
    );

    private final Setting<Boolean> pauseAuras = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-auras")
        .description("Pauses combat auras while eating.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseWork = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-work")
        .description("Pauses AutoFarm, Nuker, and VeinMiner while eating.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> finishEating = sgGeneral.add(new BoolSetting.Builder()
        .name("finish-eating")
        .description("Finishes the current food item instead of cancelling mid-bite.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseOnElytra = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-on-elytra")
        .description("Avoids eating while gliding with an Elytra.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> searchInventory = sgGeneral.add(new BoolSetting.Builder()
        .name("search-inventory")
        .description("Searches the full inventory for food when none is in your hotbar.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> swapHotbarSlot = sgGeneral.add(new IntSetting.Builder()
        .name("swap-slot")
        .description("Fallback hotbar slot (1-9) used to pull food from inventory when hotbar is full.")
        .defaultValue(9)
        .range(1, 9)
        .sliderRange(1, 9)
        .visible(searchInventory::get)
        .build()
    );

    private final Setting<Priority> prioritise = sgGeneral.add(new EnumSetting.Builder<Priority>()
        .name("food-priority")
        .description("Which aspect of the food to prioritise selecting for.")
        .defaultValue(Priority.Saturation)
        .build()
    );

    // Threshold
    private final Setting<ThresholdMode> thresholdMode = sgThreshold.add(new EnumSetting.Builder<ThresholdMode>()
        .name("threshold-mode")
        .description("The threshold mode to trigger auto eat.\n'Both' == health AND hunger, 'Any' == health OR hunger")
        .defaultValue(ThresholdMode.Any)
        .build()
    );

    private final Setting<Double> healthThreshold = sgThreshold.add(new DoubleSetting.Builder()
        .name("health-threshold")
        .description("The level of health you eat at.")
        .defaultValue(10)
        .range(1, 19)
        .sliderRange(1, 19)
        .visible(() -> thresholdMode.get() != ThresholdMode.Hunger)
        .build()
    );

    private final Setting<Integer> hungerThreshold = sgThreshold.add(new IntSetting.Builder()
        .name("hunger-threshold")
        .description("The level of hunger you eat at.")
        .defaultValue(16)
        .range(1, 19)
        .sliderRange(1, 19)
        .visible(() -> thresholdMode.get() != ThresholdMode.Health)
        .build()
    );

    // Emergency (RusherHack survival protection)
    private final Setting<Boolean> emergencyGapple = sgEmergency.add(new BoolSetting.Builder()
        .name("emergency-gapple")
        .description("Overrides blacklist to eat a Golden Apple when health drops critically low or on fire.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> emergencyHealth = sgEmergency.add(new DoubleSetting.Builder()
        .name("emergency-health")
        .description("Health threshold for emergency Golden Apple eating.")
        .defaultValue(8.0)
        .range(1.0, 19.0)
        .sliderRange(2.0, 16.0)
        .visible(emergencyGapple::get)
        .build()
    );

    private final Setting<Boolean> eatOnFire = sgEmergency.add(new BoolSetting.Builder()
        .name("eat-on-fire")
        .description("Triggers emergency Golden Apple eating when burning or in lava.")
        .defaultValue(false)
        .visible(emergencyGapple::get)
        .build()
    );

    private final Setting<Boolean> allowEnchantedGapple = sgEmergency.add(new BoolSetting.Builder()
        .name("allow-egap")
        .description("Allows eating Enchanted Golden Apples in emergencies when no regular Golden Apple is available.")
        .defaultValue(false)
        .visible(emergencyGapple::get)
        .build()
    );

    // Module state
    public boolean eating;
    private int slot, prevSlot;
    private int swappedFromSlot = -1;
    private int swappedToHotbar = -1;

    private final List<Class<? extends Module>> pausedModules = new ReferenceArrayList<>();

    public AutoEat() {
        super(Categories.Player, "eat", "Automatically eats food with smart inventory swap and emergency gapple support.", "auto-eat");
    }

    @Override
    public void onDeactivate() {
        if (eating) stopEating();
    }

    @EventHandler(priority = EventPriority.LOW)
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;
        if (Modules.get().get(AutoGap.class).isEating()) return;

        if (pauseOnElytra.get() && mc.player.isFallFlying()) {
            if (eating) stopEating();
            return;
        }

        if (eating) {
            boolean stillMidBite = finishEating.get() && mc.player.isUsingItem() && Utils.isFood(mc.player.getUseItem());
            if (!shouldEat() && !stillMidBite) {
                stopEating();
                return;
            }

            ItemStack current = slot == SlotUtils.OFFHAND ? mc.player.getOffhandItem() : mc.player.getInventory().getItem(slot);
            if (!Utils.isFood(current)) {
                int newSlot = findSlot();
                if (newSlot == -1) {
                    stopEating();
                    return;
                }
                changeSlot(newSlot);
            }

            eat();
            return;
        }

        if (shouldEat()) {
            startEating();
        }
    }

    @EventHandler
    private void onItemUseCrosshairTarget(ItemUseCrosshairTargetEvent event) {
        if (eating) event.target = null;
    }

    private void startEating() {
        prevSlot = mc.player.getInventory().getSelectedSlot();
        swappedFromSlot = -1;
        swappedToHotbar = -1;

        eat();
        if (!eating) return;

        pausedModules.clear();
        if (pauseAuras.get()) pauseList(AURAS);
        if (pauseWork.get()) pauseList(WORK_MODULES);
    }

    private void pauseList(Class<? extends Module>[] classes) {
        for (Class<? extends Module> klass : classes) {
            Module module = Modules.get().get(klass);
            if (module != null && module.isActive()) {
                pausedModules.add(klass);
                module.toggle();
            }
        }
    }

    private void eat() {
        if (!changeSlot(slot)) return;
        setPressed(true);
        if (!mc.player.isUsingItem()) Utils.rightClick();

        eating = true;
    }

    private void stopEating() {
        setPressed(false);

        if (swappedFromSlot != -1 && swappedToHotbar != -1) {
            InvUtils.move().fromHotbar(swappedToHotbar).to(swappedFromSlot);
            swappedFromSlot = -1;
            swappedToHotbar = -1;
        }

        if (prevSlot != SlotUtils.OFFHAND) InvUtils.swap(prevSlot, false);

        eating = false;

        for (Class<? extends Module> klass : pausedModules) {
            Module module = Modules.get().get(klass);
            if (module != null && !module.isActive()) module.enable();
        }
        pausedModules.clear();
    }

    private void setPressed(boolean pressed) {
        mc.options.keyUse.setDown(pressed);
    }

    private boolean changeSlot(int targetSlot) {
        if (targetSlot == SlotUtils.OFFHAND) {
            this.slot = SlotUtils.OFFHAND;
            return true;
        }

        if (SlotUtils.isHotbar(targetSlot)) {
            InvUtils.swap(targetSlot, false);
            this.slot = targetSlot;
            return true;
        }

        // Main inventory: prefer an empty hotbar slot, otherwise swap into configured fallback hotbar slot
        int hotbarTarget = InvUtils.find(ItemStack::isEmpty, SlotUtils.HOTBAR_START, SlotUtils.HOTBAR_END).slot();
        if (hotbarTarget == -1) {
            hotbarTarget = swapHotbarSlot.get() - 1;
            swappedFromSlot = targetSlot;
            swappedToHotbar = hotbarTarget;
        }

        InvUtils.move().from(targetSlot).toHotbar(hotbarTarget);
        InvUtils.swap(hotbarTarget, false);
        this.slot = hotbarTarget;
        return true;
    }

    private boolean isEmergency() {
        if (!emergencyGapple.get() || mc.player == null) return false;
        if (mc.player.getHealth() <= emergencyHealth.get()) return true;
        return eatOnFire.get() && (mc.player.isOnFire() || mc.player.isInLava());
    }

    public boolean shouldEat() {
        if (mc.player == null) return false;

        boolean emergency = isEmergency();
        if (!emergency) {
            boolean healthLow = mc.player.getHealth() <= healthThreshold.get();
            boolean hungerLow = mc.player.getFoodData().getFoodLevel() <= hungerThreshold.get();
            if (!thresholdMode.get().test(healthLow, hungerLow)) return false;
        }

        slot = emergency ? findEmergencyGapple() : findSlot();
        if (slot == -1 && emergency) slot = findSlot();
        if (slot == -1) return false;

        ItemStack item = slot == SlotUtils.OFFHAND ? mc.player.getOffhandItem() : mc.player.getInventory().getItem(slot);
        FoodProperties prop = item.get(DataComponents.FOOD);
        if (prop == null || !Utils.isFood(item)) return false;

        return mc.player.getFoodData().needsFood() || prop.canAlwaysEat();
    }

    private int findEmergencyGapple() {
        Item offhand = mc.player.getOffhandItem().getItem();
        if (offhand == Items.GOLDEN_APPLE || (allowEnchantedGapple.get() && offhand == Items.ENCHANTED_GOLDEN_APPLE)) {
            return SlotUtils.OFFHAND;
        }

        int slot = findItemInRange(Items.GOLDEN_APPLE, SlotUtils.HOTBAR_START, SlotUtils.HOTBAR_END);
        if (slot != -1) return slot;

        if (allowEnchantedGapple.get()) {
            slot = findItemInRange(Items.ENCHANTED_GOLDEN_APPLE, SlotUtils.HOTBAR_START, SlotUtils.HOTBAR_END);
            if (slot != -1) return slot;
        }

        if (searchInventory.get()) {
            slot = findItemInRange(Items.GOLDEN_APPLE, SlotUtils.MAIN_START, SlotUtils.MAIN_END);
            if (slot != -1) return slot;
            if (allowEnchantedGapple.get()) {
                return findItemInRange(Items.ENCHANTED_GOLDEN_APPLE, SlotUtils.MAIN_START, SlotUtils.MAIN_END);
            }
        }

        return -1;
    }

    private int findItemInRange(Item item, int start, int end) {
        for (int i = start; i <= end; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private int findSlot() {
        Item offHandItem = mc.player.getOffhandItem().getItem();
        if (Utils.isFood(offHandItem) && !blacklist.get().contains(offHandItem)) return SlotUtils.OFFHAND;

        int found = findBestFood(SlotUtils.HOTBAR_START, SlotUtils.HOTBAR_END);
        if (found != -1) return found;

        if (searchInventory.get()) {
            return findBestFood(SlotUtils.MAIN_START, SlotUtils.MAIN_END);
        }

        return -1;
    }

    private int findBestFood(int start, int end) {
        int best = -1;
        float bestHunger = -1;

        for (int i = start; i <= end; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (!Utils.isFood(stack) || food == null) continue;

            Item item = stack.getItem();
            if (blacklist.get().contains(item)) continue;

            float hunger = prioritise.get().value(food);
            if (hunger > bestHunger) {
                bestHunger = hunger;
                best = i;
            }
        }

        return best;
    }

    @Override
    public String getInfoString() {
        return eating ? "Eating" : null;
    }

    public enum ThresholdMode {
        Health((health, _) -> health),
        Hunger((_, hunger) -> hunger),
        Any((health, hunger) -> health || hunger),
        Both((health, hunger) -> health && hunger);

        private final BooleanBinaryOperator predicate;

        ThresholdMode(BooleanBinaryOperator predicate) {
            this.predicate = predicate;
        }

        public boolean test(boolean health, boolean hunger) {
            return predicate.apply(health, hunger);
        }
    }

    public enum Priority {
        Combined,
        Hunger,
        Saturation;

        public float value(FoodProperties food) {
            return switch (this) {
                case Combined -> food.nutrition() + food.saturation();
                case Hunger -> food.nutrition();
                case Saturation -> food.saturation();
            };
        }
    }
}
