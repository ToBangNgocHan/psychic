/*
 * This file is part of the Psychic client.
 * Upgraded with LiquidBounce-inspired ChestStealer smart filtering and timing.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.InvUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class ChestStealer extends Module {
    private static final Set<Item> TRASH_ITEMS = Set.of(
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
        Items.FLOWER_POT,
        Items.GLASS_BOTTLE,
        Items.BOWL,
        Items.PAPER
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgFilter = settings.createGroup("Filter");

    private final Setting<Integer> startDelayMs = sgGeneral.add(new IntSetting.Builder()
        .name("start-delay-ms")
        .description("Human reaction delay in milliseconds after opening a chest before looting.")
        .defaultValue(120)
        .range(0, 1000)
        .sliderRange(0, 400)
        .build()
    );

    private final Setting<Integer> delayMs = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ms")
        .description("Base delay in milliseconds between looting each slot.")
        .defaultValue(80)
        .range(0, 1000)
        .sliderRange(0, 400)
        .build()
    );

    private final Setting<Boolean> randomDelay = sgGeneral.add(new BoolSetting.Builder()
        .name("random-delay")
        .description("Adds natural Gaussian-like jitter to looting delays.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SelectionMode> selectionMode = sgGeneral.add(new EnumSetting.Builder<SelectionMode>()
        .name("selection-mode")
        .description("Order in which items are taken from the chest (LiquidBounce style).")
        .defaultValue(SelectionMode.Nearest)
        .build()
    );

    private final Setting<Boolean> autoClose = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-close")
        .description("Closes the chest automatically once all allowed items are taken.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> closeDelayMs = sgGeneral.add(new IntSetting.Builder()
        .name("close-delay-ms")
        .description("Delay in milliseconds before auto-closing an empty chest.")
        .defaultValue(100)
        .range(0, 600)
        .sliderRange(0, 300)
        .visible(autoClose::get)
        .build()
    );

    // Filter

    private final Setting<Boolean> checkTitle = sgFilter.add(new BoolSetting.Builder()
        .name("check-title")
        .description("Only loots real chests/containers and ignores custom server GUI menus.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> skipTrash = sgFilter.add(new BoolSetting.Builder()
        .name("skip-trash")
        .description("Skips common junk items like seeds, rotten flesh, sticks, and empty bottles.")
        .defaultValue(false)
        .build()
    );

    private final Setting<FilterMode> filterMode = sgFilter.add(new EnumSetting.Builder<FilterMode>()
        .name("filter-mode")
        .description("How to filter items in containers.")
        .defaultValue(FilterMode.None)
        .build()
    );

    private final Setting<List<Item>> items = sgFilter.add(new ItemListSetting.Builder()
        .name("items")
        .description("Items to whitelist or blacklist.")
        .visible(() -> filterMode.get() != FilterMode.None)
        .build()
    );

    private int lastContainerId = -1;
    private int lastTakenSlot = -1;
    private long nextActionTime;
    private long emptySince;

    public ChestStealer() {
        super(Categories.Misc, "stealer", "Automatically loots items from chests with LiquidBounce-style menu detection and human timing.", "chest-stealer");
    }

    @Override
    public void onActivate() {
        resetState();
    }

    @Override
    public void onDeactivate() {
        resetState();
    }

    private void resetState() {
        lastContainerId = -1;
        lastTakenSlot = -1;
        nextActionTime = 0;
        emptySince = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || !(mc.player.containerMenu instanceof ChestMenu chest)) {
            resetState();
            return;
        }

        if (checkTitle.get() && !isRealContainerTitle()) return;

        long now = System.currentTimeMillis();

        // Newly opened chest: apply reaction start delay
        if (chest.containerId != lastContainerId) {
            lastContainerId = chest.containerId;
            lastTakenSlot = -1;
            emptySince = 0;
            nextActionTime = now + startDelayMs.get() + computeJitter(startDelayMs.get() / 2);
            return;
        }

        if (now < nextActionTime) return;

        int containerSlots = chest.getRowCount() * 9;
        List<Integer> candidates = new ArrayList<>();

        for (int i = 0; i < containerSlots; i++) {
            Slot slot = chest.getSlot(i);
            if (!slot.hasItem()) continue;
            if (!isAllowed(slot.getItem())) continue;
            candidates.add(i);
        }

        if (!candidates.isEmpty()) {
            emptySince = 0;
            int chosen = pickSlot(candidates);
            InvUtils.shiftClick().slotId(chosen);
            lastTakenSlot = chosen;
            nextActionTime = now + delayMs.get() + computeJitter(delayMs.get());
            return;
        }

        if (autoClose.get()) {
            if (emptySince == 0) {
                emptySince = now;
            } else if (now - emptySince >= closeDelayMs.get()) {
                mc.player.closeContainer();
                resetState();
            }
        }
    }

    private int pickSlot(List<Integer> candidates) {
        return switch (selectionMode.get()) {
            case Sequential -> candidates.getFirst();
            case Random -> candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
            case Nearest -> {
                if (lastTakenSlot < 0) yield candidates.getFirst();
                int lastRow = lastTakenSlot / 9;
                int lastCol = lastTakenSlot % 9;
                int best = candidates.getFirst();
                double bestDist = Double.MAX_VALUE;
                for (int slot : candidates) {
                    int dr = (slot / 9) - lastRow;
                    int dc = (slot % 9) - lastCol;
                    double d = dr * dr + dc * dc;
                    if (d < bestDist) {
                        bestDist = d;
                        best = slot;
                    }
                }
                yield best;
            }
        };
    }

    private long computeJitter(int base) {
        if (!randomDelay.get() || base <= 0) return 0;
        double sample = Math.abs(ThreadLocalRandom.current().nextGaussian()) * (base * 0.45);
        return Math.min(base, Math.round(sample));
    }

    private boolean isRealContainerTitle() {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return false;
        String title = screen.getTitle().getString().toLowerCase(Locale.ROOT).trim();
        return title.equals("chest")
            || title.equals("large chest")
            || title.equals("barrel")
            || title.equals("ender chest")
            || title.equals("minecart with chest")
            || title.contains("chest")
            || title.contains("barrel")
            || title.contains("shulker");
    }

    private boolean isAllowed(ItemStack stack) {
        if (skipTrash.get() && TRASH_ITEMS.contains(stack.getItem())) return false;
        return switch (filterMode.get()) {
            case None -> true;
            case Whitelist -> items.get().contains(stack.getItem());
            case Blacklist -> !items.get().contains(stack.getItem());
        };
    }

    public enum SelectionMode {
        Sequential,
        Nearest,
        Random
    }

    public enum FilterMode {
        None,
        Whitelist,
        Blacklist
    }
}
