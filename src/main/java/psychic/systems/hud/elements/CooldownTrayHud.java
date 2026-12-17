/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's CooldownTray (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.hud.elements;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static psychic.Psychic.mc;

public class CooldownTrayHud extends HudElement {
    public static final HudElementInfo<CooldownTrayHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "cooldown-tray",
        "Displays active item cooldowns (pearls, wind charges, shield, chorus fruit, etc.) with live progress bars.",
        CooldownTrayHud::new
    );

    private static final List<Item> TRACKED_DEFAULTS = List.of(
        Items.ENDER_PEARL,
        Items.WIND_CHARGE,
        Items.CHORUS_FRUIT,
        Items.SHIELD,
        Items.GOLDEN_APPLE,
        Items.ENCHANTED_GOLDEN_APPLE,
        Items.GOAT_HORN
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Layout> layout = sgGeneral.add(new EnumSetting.Builder<Layout>()
        .name("layout")
        .description("Tray orientation.")
        .defaultValue(Layout.Horizontal)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("HUD element scale.")
        .defaultValue(1.0)
        .range(0.5, 2.5)
        .sliderRange(0.75, 2.0)
        .build()
    );

    private final Setting<Boolean> scanInventory = sgGeneral.add(new BoolSetting.Builder()
        .name("scan-inventory")
        .description("Automatically detects any other item on cooldown in your inventory.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background-color")
        .description("Card background color.")
        .defaultValue(new SettingColor(14, 16, 24, 175))
        .build()
    );

    private final Setting<SettingColor> barColor = sgColors.add(new ColorSetting.Builder()
        .name("bar-color")
        .description("Cooldown progress bar color.")
        .defaultValue(new SettingColor(135, 95, 255, 240))
        .build()
    );

    private final Setting<SettingColor> textColor = sgColors.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Percentage text color.")
        .defaultValue(new SettingColor(240, 240, 250, 255))
        .build()
    );

    private final List<CooldownEntry> activeEntries = new ArrayList<>();

    public CooldownTrayHud() {
        super(INFO);
    }

    @Override
    public void tick(HudRenderer renderer) {
        activeEntries.clear();

        if (mc.player != null) {
            ItemCooldowns cooldowns = mc.player.getCooldowns();
            Map<Identifier, CooldownEntry> byGroup = new LinkedHashMap<>();

            for (Item item : TRACKED_DEFAULTS) {
                ItemStack stack = new ItemStack(item);
                float pct = cooldowns.getCooldownPercent(stack, 0.0f);
                if (pct > 0.001f) {
                    Identifier group = cooldowns.getCooldownGroup(stack);
                    byGroup.putIfAbsent(group, new CooldownEntry(stack, pct));
                }
            }

            if (scanInventory.get()) {
                int invSize = mc.player.getInventory().getContainerSize();
                for (int i = 0; i < invSize; i++) {
                    ItemStack stack = mc.player.getInventory().getItem(i);
                    if (stack.isEmpty()) continue;
                    float pct = cooldowns.getCooldownPercent(stack, 0.0f);
                    if (pct > 0.001f) {
                        Identifier group = cooldowns.getCooldownGroup(stack);
                        byGroup.putIfAbsent(group, new CooldownEntry(stack.copyWithCount(1), pct));
                    }
                }
            }

            activeEntries.addAll(byGroup.values());
        }

        if (activeEntries.isEmpty() && isInEditor()) {
            activeEntries.add(new CooldownEntry(new ItemStack(Items.ENDER_PEARL), 0.68f));
            activeEntries.add(new CooldownEntry(new ItemStack(Items.SHIELD), 0.35f));
        }

        double s = scale.get();
        double slotW = 30.0 * s;
        double slotH = 30.0 * s;
        double gap = 4.0 * s;
        int count = Math.max(activeEntries.size(), isInEditor() ? 2 : 0);

        if (count == 0) {
            setSize(0, 0);
            return;
        }

        if (layout.get() == Layout.Horizontal) {
            setSize(count * slotW + (count - 1) * gap, slotH);
        } else {
            setSize(slotW, count * slotH + (count - 1) * gap);
        }
    }

    @Override
    public void render(HudRenderer renderer) {
        if (activeEntries.isEmpty()) return;

        double s = scale.get();
        double slotW = 30.0 * s;
        double slotH = 30.0 * s;
        double gap = 4.0 * s;
        double barH = Math.max(2.0, 3.0 * s);
        double textScale = 0.72 * s;

        double curX = this.x;
        double curY = this.y;

        Color bg = backgroundColor.get();
        Color bar = barColor.get();
        Color txt = textColor.get();

        for (CooldownEntry entry : activeEntries) {
            final double cardX = curX;
            final double cardY = curY;

            // Card background & remaining progress bar
            renderer.quad(cardX, cardY, slotW, slotH, bg);
            renderer.quad(cardX, cardY + slotH - barH, slotW * entry.progress, barH, bar);

            // Item icon
            renderer.post(() -> renderer.item(entry.stack, (int) Math.round(cardX + (slotW - 16.0 * s) / 2.0), (int) Math.round(cardY + 2.0 * s), (float) s, false));

            // Cooldown percentage label
            String pctText = Math.round(entry.progress * 100.0f) + "%";
            double tw = renderer.textWidth(pctText, true, textScale);
            renderer.text(pctText, cardX + (slotW - tw) / 2.0, cardY + slotH - barH - renderer.textHeight(true, textScale) - 1.0 * s, txt, true, textScale);

            if (layout.get() == Layout.Horizontal) curX += slotW + gap;
            else curY += slotH + gap;
        }
    }

    private record CooldownEntry(ItemStack stack, float progress) {
    }

    public enum Layout {
        Horizontal,
        Vertical
    }
}
