/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's ChestStealer.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.InvUtils;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class ChestStealer extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delayMs = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ms")
        .description("Delay in milliseconds between looting each slot.")
        .defaultValue(80)
        .range(0, 1000)
        .sliderRange(0, 400)
        .build()
    );

    private final Setting<Boolean> randomDelay = sgGeneral.add(new BoolSetting.Builder()
        .name("random-delay")
        .description("Adds random jitter up to the base delay.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoClose = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-close")
        .description("Closes the chest automatically once all allowed items are taken.")
        .defaultValue(true)
        .build()
    );

    private final Setting<FilterMode> filterMode = sgGeneral.add(new EnumSetting.Builder<FilterMode>()
        .name("filter-mode")
        .description("How to filter items in containers.")
        .defaultValue(FilterMode.None)
        .build()
    );

    private final Setting<List<Item>> items = sgGeneral.add(new ItemListSetting.Builder()
        .name("items")
        .description("Items to whitelist or blacklist.")
        .visible(() -> filterMode.get() != FilterMode.None)
        .build()
    );

    private long nextActionTime;

    public ChestStealer() {
        super(Categories.Misc, "chest-stealer", "Automatically loots items from open chests and containers.");
    }

    @Override
    public void onActivate() {
        nextActionTime = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || !(mc.player.containerMenu instanceof ChestMenu chest)) return;

        long now = System.currentTimeMillis();
        if (now < nextActionTime) return;

        int containerSlots = chest.getRowCount() * 9;
        boolean foundTakeable = false;

        for (int i = 0; i < containerSlots; i++) {
            Slot slot = chest.getSlot(i);
            if (!slot.hasItem()) continue;
            if (!isAllowed(slot.getItem())) continue;

            foundTakeable = true;
            InvUtils.shiftClick().slotId(i);

            int base = delayMs.get();
            int jitter = (randomDelay.get() && base > 0) ? ThreadLocalRandom.current().nextInt(base) : 0;
            nextActionTime = now + base + jitter;
            return;
        }

        if (!foundTakeable && autoClose.get()) {
            mc.player.closeContainer();
        }
    }

    private boolean isAllowed(ItemStack stack) {
        return switch (filterMode.get()) {
            case None -> true;
            case Whitelist -> items.get().contains(stack.getItem());
            case Blacklist -> !items.get().contains(stack.getItem());
        };
    }

    public enum FilterMode {
        None,
        Whitelist,
        Blacklist
    }
}
