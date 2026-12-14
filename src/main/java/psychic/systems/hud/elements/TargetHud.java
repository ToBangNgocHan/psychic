/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's TargetHud.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.systems.modules.Modules;
import psychic.systems.modules.combat.KillAura;
import psychic.utils.entity.CombatTracker;
import psychic.utils.entity.SortPriority;
import psychic.utils.entity.TargetUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import static psychic.Psychic.mc;

public class TargetHud extends HudElement {
    public static final HudElementInfo<TargetHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "target-hud",
        "Displays a ThunderHack-style combat card for your current target.",
        TargetHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Fallback search range for nearest player when no active combat target exists.")
        .defaultValue(12.0)
        .min(3.0)
        .sliderRange(4.0, 32.0)
        .build()
    );

    private final Setting<Boolean> showPops = sgGeneral.add(new BoolSetting.Builder()
        .name("show-pops")
        .description("Displays the target's totem pop count.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showWinStatus = sgGeneral.add(new BoolSetting.Builder()
        .name("show-win-status")
        .description("Shows whether you are Winning, Losing, or Tied by total HP.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of the Target HUD.")
        .defaultValue(1.0)
        .min(0.6)
        .sliderRange(0.6, 2.0)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background")
        .description("Card background color.")
        .defaultValue(new SettingColor(18, 18, 24, 185))
        .build()
    );

    private final Setting<SettingColor> accentColor = sgColors.add(new ColorSetting.Builder()
        .name("accent")
        .description("Accent and health bar gradient start color.")
        .defaultValue(new SettingColor(135, 95, 255, 255))
        .build()
    );

    private final Setting<SettingColor> accentEndColor = sgColors.add(new ColorSetting.Builder()
        .name("accent-end")
        .description("Health bar gradient end color.")
        .defaultValue(new SettingColor(80, 210, 255, 255))
        .build()
    );

    private final Setting<SettingColor> textColor = sgColors.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Primary text color.")
        .defaultValue(new SettingColor(245, 245, 250, 255))
        .build()
    );

    private static final Color WIN_COLOR = new Color(70, 235, 110);
    private static final Color LOSE_COLOR = new Color(245, 75, 75);
    private static final Color TIE_COLOR = new Color(240, 210, 70);
    private static final Color BAR_BG = new Color(40, 40, 50, 200);
    private static final Color ABSORP_COLOR = new Color(245, 200, 60, 235);
    private static final Color SUB_TEXT = new Color(180, 185, 195);

    private double animatedHpRatio = 1.0;

    public TargetHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double width = 165 * s;
        double height = 50 * s;
        setSize(width, height);

        Player target = resolveTarget();
        if (target == null && !isInEditor()) return;

        String name = target != null ? target.getName().getString() : "TargetPlayer";
        float hp = target != null ? target.getHealth() : 14.5f;
        float maxHp = target != null ? Math.max(1f, target.getMaxHealth()) : 20.0f;
        float absorp = target != null ? target.getAbsorptionAmount() : 4.0f;
        double dist = target != null && mc.player != null ? mc.player.distanceTo(target) : 3.2;
        int pops = target != null ? CombatTracker.getPops(target) : 2;

        double targetRatio = Math.max(0.0, Math.min(1.0, hp / maxHp));
        animatedHpRatio += (targetRatio - animatedHpRatio) * Math.min(1.0, renderer.delta * 10.0);

        // Card background + top accent bar
        renderer.quad(x, y, width, height, backgroundColor.get());
        renderer.quad(x, y, width, 2 * s, accentColor.get(), accentEndColor.get(), accentEndColor.get(), accentColor.get());

        double pad = 7 * s;
        double curY = y + 6 * s;

        // Name
        renderer.text(name, x + pad, curY, textColor.get(), true, s);

        // Win / Lose tag on top right
        if (showWinStatus.get()) {
            String status = "DRAW";
            Color statusCol = TIE_COLOR;
            if (target != null && mc.player != null) {
                float myTotal = mc.player.getHealth() + mc.player.getAbsorptionAmount();
                float theirTotal = hp + absorp;
                if (myTotal > theirTotal + 0.5f) {
                    status = "WIN";
                    statusCol = WIN_COLOR;
                } else if (myTotal + 0.5f < theirTotal) {
                    status = "LOSE";
                    statusCol = LOSE_COLOR;
                }
            } else {
                status = "WIN";
                statusCol = WIN_COLOR;
            }
            double sw = renderer.textWidth(status, true, s * 0.8);
            renderer.text(status, x + width - pad - sw, curY + 1 * s, statusCol, true, s * 0.8);
        }

        // Info line: HP | Dist | Pops
        curY += renderer.textHeight(true, s) + 3 * s;
        StringBuilder info = new StringBuilder();
        info.append(String.format("%.1f HP", hp + absorp));
        info.append(String.format("  %.1fm", dist));
        if (showPops.get() && pops > 0) {
            info.append("  -").append(pops);
        }
        renderer.text(info.toString(), x + pad, curY, SUB_TEXT, true, s * 0.8);

        // Health bar
        double barY = y + height - 10 * s;
        double barW = width - pad * 2;
        double barH = 5 * s;

        renderer.quad(x + pad, barY, barW, barH, BAR_BG);
        double fillW = barW * animatedHpRatio;
        if (fillW > 0.5) {
            renderer.quad(x + pad, barY, fillW, barH, accentColor.get(), accentEndColor.get(), accentEndColor.get(), accentColor.get());
        }
        if (absorp > 0) {
            double absorpW = Math.min(barW, barW * (absorp / maxHp));
            renderer.quad(x + pad, barY + barH - 1.5 * s, absorpW, 1.5 * s, ABSORP_COLOR);
        }
    }

    private Player resolveTarget() {
        if (mc.player == null || mc.level == null) return null;

        KillAura ka = Modules.get().get(KillAura.class);
        if (ka != null && ka.isActive()) {
            Entity t = ka.getTarget();
            if (t instanceof Player p) return p;
        }

        Player last = CombatTracker.getLastTarget();
        if (last != null) return last;

        return TargetUtils.getPlayerTarget(range.get(), SortPriority.LowestDistance);
    }
}
