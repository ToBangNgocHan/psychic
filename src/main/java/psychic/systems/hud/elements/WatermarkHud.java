/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's WaterMark HUD.
 */

package psychic.systems.hud.elements;

import psychic.Psychic;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.entity.EntityUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.TickRate;

import static psychic.Psychic.mc;

public class WatermarkHud extends HudElement {
    public static final HudElementInfo<WatermarkHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "watermark",
        "Displays a modern ThunderHack-style Psychic watermark bar with FPS, Ping, and TPS.",
        WatermarkHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> showUser = sgGeneral.add(new BoolSetting.Builder()
        .name("show-username")
        .description("Shows your player username.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showFps = sgGeneral.add(new BoolSetting.Builder()
        .name("show-fps")
        .description("Shows current FPS.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showPing = sgGeneral.add(new BoolSetting.Builder()
        .name("show-ping")
        .description("Shows your latency in ms.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showTps = sgGeneral.add(new BoolSetting.Builder()
        .name("show-tps")
        .description("Shows server TPS.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of the Watermark HUD.")
        .defaultValue(1.0)
        .min(0.6)
        .sliderRange(0.6, 2.0)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background")
        .description("Background color.")
        .defaultValue(new SettingColor(18, 18, 24, 185))
        .build()
    );

    private final Setting<SettingColor> accentStart = sgGeneral.add(new ColorSetting.Builder()
        .name("accent-start")
        .description("Accent gradient start color.")
        .defaultValue(new SettingColor(135, 95, 255, 255))
        .build()
    );

    private final Setting<SettingColor> accentEnd = sgGeneral.add(new ColorSetting.Builder()
        .name("accent-end")
        .description("Accent gradient end color.")
        .defaultValue(new SettingColor(80, 210, 255, 255))
        .build()
    );

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Info text color.")
        .defaultValue(new SettingColor(235, 238, 245, 255))
        .build()
    );

    private static final Color SEP_COLOR = new Color(115, 120, 135);

    public WatermarkHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double padX = 7 * s;
        double padY = 5 * s;

        String brand = Psychic.NAME + " " + Psychic.VERSION;
        StringBuilder details = new StringBuilder();

        if (showUser.get()) {
            String user = mc.getUser() != null ? mc.getUser().getName() : "Player";
            details.append(" | ").append(user);
        }
        if (showFps.get()) {
            details.append(" | ").append(mc.getFps()).append(" FPS");
        }
        if (showPing.get()) {
            int ping = mc.player != null ? EntityUtils.getPing(mc.player) : 0;
            details.append(" | ").append(ping).append("ms");
        }
        if (showTps.get()) {
            details.append(String.format(" | %.1f TPS", TickRate.INSTANCE.getTickRate()));
        }

        String infoStr = details.toString();
        double brandW = renderer.textWidth(brand, true, s * 0.92);
        double infoW = renderer.textWidth(infoStr, true, s * 0.88);
        double textH = renderer.textHeight(true, s * 0.92);

        double width = padX * 2 + brandW + infoW;
        double height = padY * 2 + textH;
        setSize(width, height);

        renderer.quad(x, y, width, height, backgroundColor.get());
        renderer.quad(x, y, width, 2 * s, accentStart.get(), accentEnd.get(), accentEnd.get(), accentStart.get());

        double nx = renderer.text(brand, x + padX, y + padY, accentStart.get(), true, s * 0.92);
        if (!infoStr.isEmpty()) {
            renderer.text(infoStr, nx, y + padY + 0.5 * s, textColor.get(), true, s * 0.88);
        }
    }
}
