/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's KeyThrowModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.Keybind;
import psychic.utils.misc.TickJitter;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;

public class KeyThrow extends Module {
    private final SettingGroup sgBinds = settings.createGroup("Throw Keybinds");
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Keybind> pearlKey = sgBinds.add(new KeybindSetting.Builder()
        .name("pearl-key")
        .description("Keybind to instantly throw an Ender Pearl from your hotbar.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> windChargeKey = sgBinds.add(new KeybindSetting.Builder()
        .name("wind-charge-key")
        .description("Keybind to instantly fire a Wind Charge from your hotbar.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> xpKey = sgBinds.add(new KeybindSetting.Builder()
        .name("xp-key")
        .description("Hold keybind to throw Experience Bottles from your hotbar.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> potionKey = sgBinds.add(new KeybindSetting.Builder()
        .name("splash-potion-key")
        .description("Keybind to throw a Splash Potion from your hotbar.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Returns to your previous hotbar slot after throwing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> returnDelay = sgGeneral.add(new IntSetting.Builder()
        .name("return-delay")
        .description("Base tick delay before restoring your previous slot.")
        .defaultValue(1)
        .range(1, 6)
        .sliderRange(1, 4)
        .visible(swapBack::get)
        .build()
    );

    private boolean pearlHeld, windHeld, potionHeld;
    private int previousSlot = -1;
    private int returnTimer;

    public KeyThrow() {
        super(Categories.Combat, "key-throw", "Dedicated quick-throw hotkeys for Ender Pearls, Wind Charges, XP Bottles, and Splash Potions.", "quick-throw");
    }

    @Override
    public void onDeactivate() {
        restoreSlot();
        pearlHeld = false;
        windHeld = false;
        potionHeld = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.gameMode == null || mc.gui.screen() != null) {
            return;
        }

        if (returnTimer > 0 && --returnTimer == 0) {
            restoreSlot();
        }

        boolean pDown = pearlKey.get().isSet() && pearlKey.get().isPressed();
        if (pDown && !pearlHeld) throwItem(Items.ENDER_PEARL);
        pearlHeld = pDown;

        boolean wDown = windChargeKey.get().isSet() && windChargeKey.get().isPressed();
        if (wDown && !windHeld) throwItem(Items.WIND_CHARGE);
        windHeld = wDown;

        boolean potDown = potionKey.get().isSet() && potionKey.get().isPressed();
        if (potDown && !potionHeld) throwItem(Items.SPLASH_POTION);
        potionHeld = potDown;

        if (xpKey.get().isSet() && xpKey.get().isPressed()) {
            throwItem(Items.EXPERIENCE_BOTTLE);
        }
    }

    private void throwItem(Item item) {
        FindItemResult found = InvUtils.findInHotbar(item);
        if (!found.found()) return;

        if (found.isOffhand()) {
            mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
            mc.player.swing(InteractionHand.OFF_HAND);
            return;
        }

        int cur = mc.player.getInventory().getSelectedSlot();
        if (cur != found.slot()) {
            if (swapBack.get() && previousSlot == -1) previousSlot = cur;
            InvUtils.swap(found.slot(), false);
        }

        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.player.swing(InteractionHand.MAIN_HAND);

        if (swapBack.get() && previousSlot != -1) {
            returnTimer = TickJitter.apply(returnDelay.get());
        }
    }

    private void restoreSlot() {
        if (previousSlot >= 0 && previousSlot < 9 && mc.player != null) {
            InvUtils.swap(previousSlot, false);
        }
        previousSlot = -1;
        returnTimer = 0;
    }
}
