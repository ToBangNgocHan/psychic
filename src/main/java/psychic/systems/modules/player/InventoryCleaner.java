/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's ModuleInventoryCleaner.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.Utils;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class InventoryCleaner extends Module {
    private static final Set<Item> JUNK_ITEMS = Set.of(
        Items.ROTTEN_FLESH,
        Items.SPIDER_EYE,
        Items.POISONOUS_POTATO,
        Items.WHEAT_SEEDS,
        Items.BEETROOT_SEEDS,
        Items.MELON_SEEDS,
        Items.PUMPKIN_SEEDS,
        Items.STRING,
        Items.BONE,
        Items.STICK,
        Items.FEATHER,
        Items.FLINT,
        Items.GRAVEL,
        Items.SAND,
        Items.DIRT,
        Items.GLASS_BOTTLE,
        Items.BOWL,
        Items.PAPER,
        Items.FLOWER_POT,
        Items.EXPERIENCE_BOTTLE
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSort = settings.createGroup("Hotbar Sort");

    private final Setting<Integer> delayMs = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ms")
        .description("Delay in milliseconds between inventory actions.")
        .defaultValue(90)
        .range(0, 800)
        .sliderRange(20, 400)
        .build()
    );

    private final Setting<Boolean> randomDelay = sgGeneral.add(new BoolSetting.Builder()
        .name("random-delay")
        .description("Adds natural Gaussian jitter to action delays.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyInInventory = sgGeneral.add(new BoolSetting.Builder()
        .name("only-in-inventory")
        .description("Only cleans and sorts while your inventory screen is open (anti-cheat bypass).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> stopWhileMoving = sgGeneral.add(new BoolSetting.Builder()
        .name("stop-while-moving")
        .description("Pauses cleaning while moving.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> dropWorseGear = sgGeneral.add(new BoolSetting.Builder()
        .name("drop-worse-gear")
        .description("Drops inferior duplicate swords, tools, bows, and armor pieces.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> dropJunk = sgGeneral.add(new BoolSetting.Builder()
        .name("drop-junk")
        .description("Drops common junk items (seeds, sticks, rotten flesh, etc.).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> maxBlockStacks = sgGeneral.add(new IntSetting.Builder()
        .name("max-block-stacks")
        .description("Maximum number of full building block stacks to keep (0 = unlimited).")
        .defaultValue(2)
        .range(0, 12)
        .sliderRange(0, 8)
        .build()
    );

    private final Setting<List<Item>> keepItems = sgGeneral.add(new ItemListSetting.Builder()
        .name("always-keep")
        .description("Items that will never be dropped.")
        .build()
    );

    // Hotbar sorting

    private final Setting<Boolean> sortHotbar = sgSort.add(new BoolSetting.Builder()
        .name("sort-hotbar")
        .description("Automatically places your best sword, bow/rod, and tools into preferred hotbar slots.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> swordSlot = sgSort.add(new IntSetting.Builder()
        .name("sword-slot")
        .description("Preferred hotbar slot (1-9) for your best sword (0 = disabled).")
        .defaultValue(1)
        .range(0, 9)
        .sliderRange(0, 9)
        .visible(sortHotbar::get)
        .build()
    );

    private final Setting<Integer> bowSlot = sgSort.add(new IntSetting.Builder()
        .name("bow-slot")
        .description("Preferred hotbar slot (1-9) for your best bow (0 = disabled).")
        .defaultValue(2)
        .range(0, 9)
        .sliderRange(0, 9)
        .visible(sortHotbar::get)
        .build()
    );

    private final Setting<Integer> pickaxeSlot = sgSort.add(new IntSetting.Builder()
        .name("pickaxe-slot")
        .description("Preferred hotbar slot (1-9) for your best pickaxe (0 = disabled).")
        .defaultValue(3)
        .range(0, 9)
        .sliderRange(0, 9)
        .visible(sortHotbar::get)
        .build()
    );

    private long nextActionTime;

    public InventoryCleaner() {
        super(Categories.Player, "inv-clean", "Automatically drops junk/inferior gear and sorts hotbar (LiquidBounce style).", "inventory-cleaner");
    }

    @Override
    public void onActivate() {
        nextActionTime = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;
        if (onlyInInventory.get() && !(mc.gui.screen() instanceof InventoryScreen)) return;
        if (!onlyInInventory.get() && mc.gui.screen() != null && !(mc.gui.screen() instanceof InventoryScreen)) return;
        if (stopWhileMoving.get() && PlayerUtils.isMoving()) return;

        long now = System.currentTimeMillis();
        if (now < nextActionTime) return;

        int bestSwordSlot = findBestSlot(stack -> stack.is(ItemTags.SWORDS), this::scoreWeapon);
        int bestPickSlot = findBestSlot(stack -> stack.is(ItemTags.PICKAXES), this::scoreTool);
        int bestAxeSlot = findBestSlot(stack -> stack.is(ItemTags.AXES), this::scoreWeapon);
        int bestShovelSlot = findBestSlot(stack -> stack.is(ItemTags.SHOVELS), this::scoreTool);
        int bestBowSlot = findBestSlot(stack -> stack.getItem() instanceof BowItem, this::scoreBow);

        int[] bestArmorSlots = new int[]{-1, -1, -1, -1};
        double[] bestArmorScores = new double[]{-1, -1, -1, -1};
        EquipmentSlot[] armorTypes = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

        for (int a = 0; a < 4; a++) {
            ItemStack equipped = mc.player.getItemBySlot(armorTypes[a]);
            if (!equipped.isEmpty() && isArmorFor(equipped, armorTypes[a])) {
                bestArmorScores[a] = scoreArmor(equipped);
            }
            for (int i = 0; i < 36; i++) {
                ItemStack s = mc.player.getInventory().getItem(i);
                if (!s.isEmpty() && isArmorFor(s, armorTypes[a])) {
                    double sc = scoreArmor(s);
                    if (sc > bestArmorScores[a]) {
                        bestArmorScores[a] = sc;
                        bestArmorSlots[a] = i;
                    }
                }
            }
        }

        // 1. Hotbar sorting
        if (sortHotbar.get()) {
            if (trySort(bestSwordSlot, swordSlot.get())) {
                scheduleNext(now);
                return;
            }
            if (trySort(bestBowSlot, bowSlot.get())) {
                scheduleNext(now);
                return;
            }
            if (trySort(bestPickSlot, pickaxeSlot.get())) {
                scheduleNext(now);
                return;
            }
        }

        // 2. Drop junk, excess blocks, and worse duplicate gear
        int keptBlockStacks = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (keepItems.get().contains(stack.getItem())) continue;

            if (dropJunk.get() && JUNK_ITEMS.contains(stack.getItem())) {
                InvUtils.drop().slot(i);
                scheduleNext(now);
                return;
            }

            if (maxBlockStacks.get() > 0 && isBuildingBlock(stack)) {
                keptBlockStacks++;
                if (keptBlockStacks > maxBlockStacks.get()) {
                    InvUtils.drop().slot(i);
                    scheduleNext(now);
                    return;
                }
                continue;
            }

            if (dropWorseGear.get()) {
                if (stack.is(ItemTags.SWORDS) && i != bestSwordSlot) {
                    InvUtils.drop().slot(i);
                    scheduleNext(now);
                    return;
                }
                if (stack.is(ItemTags.PICKAXES) && i != bestPickSlot) {
                    InvUtils.drop().slot(i);
                    scheduleNext(now);
                    return;
                }
                if (stack.is(ItemTags.AXES) && i != bestAxeSlot) {
                    InvUtils.drop().slot(i);
                    scheduleNext(now);
                    return;
                }
                if (stack.is(ItemTags.SHOVELS) && i != bestShovelSlot) {
                    InvUtils.drop().slot(i);
                    scheduleNext(now);
                    return;
                }
                if (stack.getItem() instanceof BowItem && i != bestBowSlot) {
                    InvUtils.drop().slot(i);
                    scheduleNext(now);
                    return;
                }
                for (int a = 0; a < 4; a++) {
                    if (isArmorFor(stack, armorTypes[a]) && i != bestArmorSlots[a]) {
                        InvUtils.drop().slot(i);
                        scheduleNext(now);
                        return;
                    }
                }
            }
        }
    }

    private boolean trySort(int sourceSlot, int preferredOneBased) {
        if (sourceSlot < 0 || preferredOneBased <= 0) return false;
        int targetSlot = preferredOneBased - 1;
        if (sourceSlot == targetSlot) return false;
        InvUtils.move().from(sourceSlot).toHotbar(targetSlot);
        return true;
    }

    private void scheduleNext(long now) {
        int base = delayMs.get();
        long jitter = (randomDelay.get() && base > 0)
            ? Math.min(base, Math.round(Math.abs(ThreadLocalRandom.current().nextGaussian()) * (base * 0.4)))
            : 0;
        nextActionTime = now + base + jitter;
    }

    private int findBestSlot(java.util.function.Predicate<ItemStack> filter, java.util.function.ToDoubleFunction<ItemStack> scorer) {
        int bestSlot = -1;
        double bestScore = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!s.isEmpty() && filter.test(s)) {
                double sc = scorer.applyAsDouble(s);
                if (sc > bestScore) {
                    bestScore = sc;
                    bestSlot = i;
                }
            }
        }
        return bestSlot;
    }

    private double scoreWeapon(ItemStack stack) {
        double score = getAttackDamage(stack);
        score += Utils.getEnchantmentLevel(stack, Enchantments.SHARPNESS) * 1.25;
        score += Utils.getEnchantmentLevel(stack, Enchantments.FIRE_ASPECT) * 1.5;
        score += Utils.getEnchantmentLevel(stack, Enchantments.KNOCKBACK) * 0.5;
        score += Utils.getEnchantmentLevel(stack, Enchantments.UNBREAKING) * 0.1;
        return score;
    }

    private double scoreTool(ItemStack stack) {
        double score = getAttackDamage(stack) * 0.5;
        String id = stack.getItem().toString();
        if (id.contains("netherite")) score += 6;
        else if (id.contains("diamond")) score += 5;
        else if (id.contains("iron")) score += 4;
        else if (id.contains("gold")) score += 3.5;
        else if (id.contains("stone")) score += 2;
        else score += 1;

        score += Utils.getEnchantmentLevel(stack, Enchantments.EFFICIENCY) * 1.2;
        score += Utils.getEnchantmentLevel(stack, Enchantments.UNBREAKING) * 0.2;
        score += Utils.getEnchantmentLevel(stack, Enchantments.FORTUNE) * 0.5;
        return score;
    }

    private double scoreBow(ItemStack stack) {
        double score = 1.0;
        score += Utils.getEnchantmentLevel(stack, Enchantments.POWER) * 2.0;
        score += Utils.getEnchantmentLevel(stack, Enchantments.FLAME) * 1.5;
        score += Utils.getEnchantmentLevel(stack, Enchantments.PUNCH) * 1.0;
        score += Utils.getEnchantmentLevel(stack, Enchantments.INFINITY) * 1.5;
        score += Utils.getEnchantmentLevel(stack, Enchantments.UNBREAKING) * 0.2;
        return score;
    }

    private double scoreArmor(ItemStack stack) {
        double score = 0;
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
            if (entry.attribute().equals(Attributes.ARMOR)) score += entry.modifier().amount() * 2.0;
            else if (entry.attribute().equals(Attributes.ARMOR_TOUGHNESS)) score += entry.modifier().amount() * 1.2;
        }
        score += Utils.getEnchantmentLevel(stack, Enchantments.PROTECTION) * 2.5;
        score += Utils.getEnchantmentLevel(stack, Enchantments.BLAST_PROTECTION) * 1.0;
        score += Utils.getEnchantmentLevel(stack, Enchantments.FEATHER_FALLING) * 0.6;
        score += Utils.getEnchantmentLevel(stack, Enchantments.UNBREAKING) * 0.2;
        score += Utils.getEnchantmentLevel(stack, Enchantments.MENDING) * 0.8;
        return score;
    }

    private double getAttackDamage(ItemStack stack) {
        double dmg = 1.0;
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
            if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)) {
                dmg += entry.modifier().amount();
            }
        }
        return dmg;
    }

    private boolean isArmorFor(ItemStack stack, EquipmentSlot slot) {
        var equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == slot && stack.getItem() != Items.ELYTRA;
    }

    private boolean isBuildingBlock(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) return false;
        Block block = blockItem.getBlock();
        return Block.isShapeFullBlock(block.defaultBlockState().getCollisionShape(mc.level, mc.player.blockPosition()));
    }
}
