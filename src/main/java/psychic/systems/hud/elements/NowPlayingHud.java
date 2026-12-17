/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's SpotifyHudModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.hud.elements;

import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.misc.MediaSession;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class NowPlayingHud extends HudElement {
    public static final HudElementInfo<NowPlayingHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "now-playing",
        "Displays the currently playing music track and progress bar from your OS media session.",
        NowPlayingHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("HUD card scale.")
        .defaultValue(1.0)
        .range(0.6, 2.5)
        .sliderRange(0.75, 2.0)
        .build()
    );

    private final Setting<Integer> maxChars = sgGeneral.add(new IntSetting.Builder()
        .name("max-chars")
        .description("Maximum characters shown per line before truncating.")
        .defaultValue(28)
        .range(12, 60)
        .sliderRange(16, 42)
        .build()
    );

    private final Setting<Boolean> hideWhenIdle = sgGeneral.add(new BoolSetting.Builder()
        .name("hide-when-idle")
        .description("Hides the HUD when no media player is active.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background")
        .description("Card background color.")
        .defaultValue(new SettingColor(14, 16, 24, 185))
        .build()
    );

    private final Setting<SettingColor> accentColor = sgColors.add(new ColorSetting.Builder()
        .name("accent")
        .description("Accent bar and progress bar color.")
        .defaultValue(new SettingColor(30, 215, 96, 245))
        .build()
    );

    private final Setting<SettingColor> titleColor = sgColors.add(new ColorSetting.Builder()
        .name("title-color")
        .description("Track title text color.")
        .defaultValue(new SettingColor(245, 245, 255, 255))
        .build()
    );

    private final Setting<SettingColor> artistColor = sgColors.add(new ColorSetting.Builder()
        .name("artist-color")
        .description("Artist subtitle color.")
        .defaultValue(new SettingColor(170, 175, 195, 240))
        .build()
    );

    private final Color trackBg = new Color(255, 255, 255, 35);

    private String cachedTitle = "";
    private String cachedArtist = "";
    private boolean cachedPlaying;
    private double cachedProgress;
    private boolean visible;

    public NowPlayingHud() {
        super(INFO);
    }

    @Override
    public void tick(HudRenderer renderer) {
        MediaSession.Snapshot snap = MediaSession.get();
        if (snap.active()) {
            visible = true;
            cachedPlaying = snap.playing();
            cachedTitle = truncate((cachedPlaying ? "▶ " : "⏸ ") + snap.title(), maxChars.get());
            cachedArtist = truncate(snap.artist().isEmpty() ? "Unknown Artist" : snap.artist(), maxChars.get());
            cachedProgress = snap.progressAt(System.currentTimeMillis());
        } else if (isInEditor() || !hideWhenIdle.get()) {
            visible = true;
            cachedPlaying = true;
            cachedTitle = "▶ Now Playing";
            cachedArtist = "Spotify / MPRIS";
            cachedProgress = 0.42;
        } else {
            visible = false;
            setSize(0, 0);
            return;
        }

        double s = scale.get();
        double titleW = renderer.textWidth(cachedTitle, true, s);
        double artistW = renderer.textWidth(cachedArtist, true, s * 0.85);
        double contentW = Math.max(110.0 * s, Math.max(titleW, artistW));
        double h = renderer.textHeight(true, s) + renderer.textHeight(true, s * 0.85) + 16.0 * s;
        setSize(contentW + 16.0 * s, h);
    }

    @Override
    public void render(HudRenderer renderer) {
        if (!visible) return;

        double s = scale.get();
        double w = getWidth();
        double h = getHeight();
        double pad = 6.0 * s;
        double barW = 2.5 * s;
        double progH = Math.max(2.0, 2.5 * s);

        Color accent = accentColor.get();

        // Card background + left accent bar
        renderer.quad(this.x, this.y, w, h, backgroundColor.get());
        renderer.quad(this.x, this.y, barW, h, accent);

        // Track title + artist
        double textX = this.x + barW + pad;
        double titleY = this.y + pad * 0.7;
        renderer.text(cachedTitle, textX, titleY, titleColor.get(), true, s);

        double artistY = titleY + renderer.textHeight(true, s) + 2.0 * s;
        renderer.text(cachedArtist, textX, artistY, artistColor.get(), true, s * 0.85);

        // Progress bar along bottom
        double barX = textX;
        double barY = this.y + h - progH - 3.0 * s;
        double barLen = Math.max(10.0, w - (barX - this.x) - pad);
        renderer.quad(barX, barY, barLen, progH, trackBg);
        renderer.quad(barX, barY, barLen * cachedProgress, progH, accent);
    }

    private static String truncate(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, Math.max(1, max - 1)) + "…";
    }
}
