/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's ElytraCount HUD.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.render.color.SettingColor;

import static psychic.Psychic.mc;

public class ElytraCountHud extends HudElement {
    public static final HudElementInfo<ElytraCountHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "elytra-count",
        "Displays usable Elytra count in your inventory and equipped Elytra durability.",
        ElytraCountHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<SettingColor> labelColor = sgGeneral.add(new ColorSetting.Builder()
        .name("label-color")
        .description("Color of the label text.")
        .defaultValue(new SettingColor(190, 195, 210, 255))
        .build()
    );

    private final Setting<SettingColor> valueColor = sgGeneral.add(new ColorSetting.Builder()
        .name("value-color")
        .description("Color of the count and durability values.")
        .defaultValue(new SettingColor(135, 110, 255, 255))
        .build()
    );

    private final Setting<Boolean> shadow = sgGeneral.add(new BoolSetting.Builder()
        .name("shadow")
        .description("Renders text with a drop shadow.")
        .defaultValue(true)
        .build()
    );

    public ElytraCountHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        int usable = 0;
        String durText = "";

        if (mc.player != null) {
            ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
            if (chest.is(Items.ELYTRA)) {
                int max = chest.getMaxDamage();
                int rem = Math.max(0, max - chest.getDamageValue());
                if (rem > 1) usable++;
                int pct = max > 0 ? (int) Math.round((rem * 100.0) / max) : 0;
                durText = " (" + pct + "%)";
            }

            for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
                ItemStack stack = mc.player.getInventory().getItem(i);
                if (stack.is(Items.ELYTRA) && stack != chest) {
                    if (stack.getMaxDamage() - stack.getDamageValue() > 1) usable++;
                }
            }
        } else if (isInEditor()) {
            usable = 3;
            durText = " (84%)";
        }

        String prefix = "Elytras: ";
        String value = usable + durText;

        double w1 = renderer.textWidth(prefix, shadow.get());
        double w2 = renderer.textWidth(value, shadow.get());
        double h = renderer.textHeight(shadow.get());
        setSize(w1 + w2, h);

        renderer.text(prefix, x, y, labelColor.get(), shadow.get());
        renderer.text(value, x + w1, y, valueColor.get(), shadow.get());
    }
}
