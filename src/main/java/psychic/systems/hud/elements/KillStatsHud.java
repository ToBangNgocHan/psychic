/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's KillStats HUD.
 */

package psychic.systems.hud.elements;

import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.entity.CombatTracker;
import psychic.utils.render.color.SettingColor;

public class KillStatsHud extends HudElement {
    public static final HudElementInfo<KillStatsHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "kill-stats",
        "Displays your session Kills, Deaths, K/D ratio, and Killstreak.",
        KillStatsHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of the Kill Stats HUD.")
        .defaultValue(1.0)
        .min(0.6)
        .sliderRange(0.6, 2.0)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background")
        .description("Background color.")
        .defaultValue(new SettingColor(18, 18, 24, 175))
        .build()
    );

    private final Setting<SettingColor> labelColor = sgGeneral.add(new ColorSetting.Builder()
        .name("label-color")
        .description("Label text color.")
        .defaultValue(new SettingColor(175, 180, 195, 255))
        .build()
    );

    private final Setting<SettingColor> valueColor = sgGeneral.add(new ColorSetting.Builder()
        .name("value-color")
        .description("Stat value text color.")
        .defaultValue(new SettingColor(135, 195, 255, 255))
        .build()
    );

    public KillStatsHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double pad = 6 * s;
        double lineH = renderer.textHeight(true, s * 0.9) + 3 * s;

        String[] labels = {"Kills: ", "Deaths: ", "K/D: ", "Streak: "};
        String[] values = {
            String.valueOf(CombatTracker.getKills()),
            String.valueOf(CombatTracker.getDeaths()),
            String.format("%.2f", CombatTracker.getKD()),
            CombatTracker.getKillStreak() + " (Best: " + CombatTracker.getBestStreak() + ")"
        };

        double maxW = 90 * s;
        for (int i = 0; i < labels.length; i++) {
            double rowW = renderer.textWidth(labels[i] + values[i], true, s * 0.9) + pad * 2;
            if (rowW > maxW) maxW = rowW;
        }

        double totalH = labels.length * lineH + pad * 2 - 3 * s;
        setSize(maxW, totalH);

        renderer.quad(x, y, maxW, totalH, backgroundColor.get());

        double curY = y + pad;
        for (int i = 0; i < labels.length; i++) {
            double nx = renderer.text(labels[i], x + pad, curY, labelColor.get(), true, s * 0.9);
            renderer.text(values[i], nx, curY, valueColor.get(), true, s * 0.9);
            curY += lineH;
        }
    }
}
