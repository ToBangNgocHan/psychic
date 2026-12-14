/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's Cooldowns HUD.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.item.Item;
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
import java.util.List;

import static psychic.Psychic.mc;

public class CooldownsHud extends HudElement {
    public static final HudElementInfo<CooldownsHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "cooldowns",
        "Displays attack cooldown, hurt immunity, and active item cooldown bars.",
        CooldownsHud::new
    );

    private static final Item[] TRACKED_ITEMS = {
        Items.ENDER_PEARL,
        Items.CHORUS_FRUIT,
        Items.SHIELD,
        Items.ENCHANTED_GOLDEN_APPLE,
        Items.WIND_CHARGE
    };

    private static final String[] TRACKED_NAMES = {
        "Pearl",
        "Chorus",
        "Shield",
        "Gapple",
        "Wind"
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> showItemCooldowns = sgGeneral.add(new BoolSetting.Builder()
        .name("item-cooldowns")
        .description("Also shows active cooldown bars for pearls, chorus fruit, shield, gapple, and wind charges.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of the Cooldowns HUD.")
        .defaultValue(1.0)
        .min(0.6)
        .sliderRange(0.6, 2.0)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background")
        .description("Background color.")
        .defaultValue(new SettingColor(18, 18, 24, 180))
        .build()
    );

    private final Setting<SettingColor> barStart = sgGeneral.add(new ColorSetting.Builder()
        .name("bar-start")
        .description("Cooldown bar gradient start color.")
        .defaultValue(new SettingColor(135, 95, 255, 255))
        .build()
    );

    private final Setting<SettingColor> barEnd = sgGeneral.add(new ColorSetting.Builder()
        .name("bar-end")
        .description("Cooldown bar gradient end color.")
        .defaultValue(new SettingColor(80, 210, 255, 255))
        .build()
    );

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Text color.")
        .defaultValue(new SettingColor(240, 242, 248, 255))
        .build()
    );

    private static final Color BAR_BG = new Color(40, 40, 52, 200);

    private double animAttack = 1.0;
    private double animHurt = 1.0;

    public CooldownsHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double width = 128 * s;
        double pad = 6 * s;
        double rowH = 12 * s;
        double headerH = renderer.textHeight(true, s * 0.85) + 6 * s;

        float targetAttack = mc.player != null ? mc.player.getAttackStrengthScale(0.5f) : 0.85f;
        float targetHurt = mc.player != null ? (1.0f - mc.player.hurtTime / 10.0f) : 1.0f;

        double lerp = Math.min(1.0, renderer.delta * 16.0);
        animAttack += (targetAttack - animAttack) * lerp;
        animHurt += (targetHurt - animHurt) * lerp;

        List<BarEntry> entries = new ArrayList<>();
        entries.add(new BarEntry("Attack", animAttack));
        entries.add(new BarEntry("Hurt", animHurt));

        if (showItemCooldowns.get() && mc.player != null) {
            for (int i = 0; i < TRACKED_ITEMS.length; i++) {
                float pct = mc.player.getCooldowns().getCooldownPercent(new ItemStack(TRACKED_ITEMS[i]), 0f);
                if (pct > 0.01f) {
                    entries.add(new BarEntry(TRACKED_NAMES[i], pct));
                }
            }
        }

        double height = headerH + entries.size() * rowH + pad;
        setSize(width, height);

        renderer.quad(x, y, width, height, backgroundColor.get());
        renderer.quad(x, y, width, 2 * s, barStart.get(), barEnd.get(), barEnd.get(), barStart.get());

        String title = "Cooldowns";
        double titleW = renderer.textWidth(title, true, s * 0.85);
        renderer.text(title, x + (width - titleW) / 2.0, y + 4 * s, textColor.get(), true, s * 0.85);

        double curY = y + headerH;
        double labelW = 42 * s;
        double barW = width - pad * 2 - labelW;
        double barH = 5 * s;

        for (BarEntry entry : entries) {
            renderer.text(entry.label, x + pad, curY, textColor.get(), true, s * 0.78);
            double bx = x + pad + labelW;
            double by = curY + 2 * s;
            renderer.quad(bx, by, barW, barH, BAR_BG);
            double fill = Math.max(0.0, Math.min(1.0, entry.progress)) * barW;
            if (fill > 0.5) {
                renderer.quad(bx, by, fill, barH, barStart.get(), barEnd.get(), barEnd.get(), barStart.get());
            }
            curY += rowH;
        }
    }

    private record BarEntry(String label, double progress) {
    }
}
