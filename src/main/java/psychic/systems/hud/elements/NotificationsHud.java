/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's Notifications HUD.
 */

package psychic.systems.hud.elements;

import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.render.NotificationManager;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.List;

public class NotificationsHud extends HudElement {
    public static final HudElementInfo<NotificationsHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "notifications",
        "Displays animated ThunderHack-style toast notifications for module toggles and combat events.",
        NotificationsHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> growUpwards = sgGeneral.add(new BoolSetting.Builder()
        .name("grow-upwards")
        .description("Stacks newer notifications upwards from the bottom of the element.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of toast notifications.")
        .defaultValue(1.0)
        .min(0.6)
        .sliderRange(0.6, 2.0)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background")
        .description("Notification card background color.")
        .defaultValue(new SettingColor(18, 18, 24, 195))
        .build()
    );

    private final Setting<SettingColor> titleColor = sgGeneral.add(new ColorSetting.Builder()
        .name("title-color")
        .description("Notification title color.")
        .defaultValue(new SettingColor(245, 245, 250, 255))
        .build()
    );

    private final Setting<SettingColor> messageColor = sgGeneral.add(new ColorSetting.Builder()
        .name("message-color")
        .description("Notification body text color.")
        .defaultValue(new SettingColor(180, 185, 198, 255))
        .build()
    );

    private static final Color COL_ENABLE = new Color(75, 230, 120);
    private static final Color COL_DISABLE = new Color(240, 80, 90);
    private static final Color COL_WARNING = new Color(245, 190, 60);
    private static final Color COL_KILL = new Color(185, 95, 255);
    private static final Color COL_INFO = new Color(80, 195, 255);

    private final Color tempBg = new Color();
    private final Color tempAccent = new Color();
    private final Color tempTitle = new Color();
    private final Color tempMsg = new Color();

    public NotificationsHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double cardW = 165 * s;
        double cardH = 30 * s;
        double gap = 4 * s;
        setSize(cardW, cardH);

        List<NotificationManager.Notification> list = NotificationManager.getActive();
        long now = System.currentTimeMillis();

        if (list.isEmpty()) {
            if (isInEditor()) {
                renderCard(renderer, x, y, cardW, cardH, s, "KillAura", "Enabled", COL_ENABLE, 0.35, 1.0);
            }
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            NotificationManager.Notification n = list.get(list.size() - 1 - i);
            double progress = n.progress(now);

            // Smooth ease-in and fade-out
            double alpha = 1.0;
            if (progress < 0.12) alpha = progress / 0.12;
            else if (progress > 0.85) alpha = (1.0 - progress) / 0.15;
            alpha = Math.max(0.0, Math.min(1.0, alpha));

            double slideOffset = (1.0 - alpha) * 18.0 * s;
            double cy = growUpwards.get()
                ? y - i * (cardH + gap)
                : y + i * (cardH + gap);

            renderCard(renderer, x + slideOffset, cy, cardW, cardH, s, n.title(), n.message(), colorFor(n.type()), progress, alpha);
        }
    }

    private void renderCard(HudRenderer renderer, double cx, double cy, double w, double h, double s, String title, String msg, Color accent, double progress, double alpha) {
        SettingColor bg = backgroundColor.get();
        SettingColor tc = titleColor.get();
        SettingColor mc = messageColor.get();

        tempBg.set(bg.r, bg.g, bg.b, (int) (bg.a * alpha));
        tempAccent.set(accent.r, accent.g, accent.b, (int) (255 * alpha));
        tempTitle.set(tc.r, tc.g, tc.b, (int) (tc.a * alpha));
        tempMsg.set(mc.r, mc.g, mc.b, (int) (mc.a * alpha));

        renderer.quad(cx, cy, w, h, tempBg);
        renderer.quad(cx, cy, 3 * s, h, tempAccent);

        // Progress bar at bottom
        double barW = (w - 3 * s) * (1.0 - progress);
        if (barW > 0.5) {
            renderer.quad(cx + 3 * s, cy + h - 2 * s, barW, 2 * s, tempAccent);
        }

        double padX = 8 * s;
        renderer.text(title, cx + padX, cy + 4 * s, tempTitle, true, s * 0.88);
        renderer.text(msg, cx + padX, cy + 4 * s + renderer.textHeight(true, s * 0.88) + 2 * s, tempMsg, true, s * 0.78);
    }

    private Color colorFor(NotificationManager.Type type) {
        return switch (type) {
            case ENABLE -> COL_ENABLE;
            case DISABLE -> COL_DISABLE;
            case WARNING -> COL_WARNING;
            case KILL -> COL_KILL;
            case INFO -> COL_INFO;
        };
    }
}
