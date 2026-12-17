/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import psychic.events.render.Render2DEvent;
import psychic.renderer.Renderer2D;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class LowHealthWarning extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> threshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("health-threshold")
        .description("Health level (HP) below which the edge warning starts fading in.")
        .defaultValue(8.0)
        .range(1.0, 20.0)
        .sliderRange(2.0, 16.0)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Boolean> includeAbsorption = sgGeneral.add(new BoolSetting.Builder()
        .name("include-absorption")
        .description("Counts golden absorption hearts toward effective health.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> pulseSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("pulse-speed")
        .description("Heartbeat pulse speed.")
        .defaultValue(4.5)
        .range(0.0, 12.0)
        .sliderRange(0.0, 10.0)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Double> borderWidth = sgGeneral.add(new DoubleSetting.Builder()
        .name("border-size")
        .description("Fraction of screen width/height covered by the edge glow.")
        .defaultValue(0.14)
        .range(0.03, 0.35)
        .sliderRange(0.05, 0.25)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Warning vignette color.")
        .defaultValue(new SettingColor(220, 25, 35, 130))
        .build()
    );

    private final Color edgeColor = new Color();
    private final Color clearColor = new Color();
    private double pulsePhase;

    public LowHealthWarning() {
        super(Categories.Render, "low-health", "Displays a pulsing crimson edge vignette when your health is critically low.", "low-health-warning");
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (mc.player == null || mc.player.isCreative() || mc.player.isSpectator()) return;

        double hp = mc.player.getHealth() + (includeAbsorption.get() ? mc.player.getAbsorptionAmount() : 0.0);
        double limit = threshold.get();
        if (hp >= limit) return;

        double severity = Math.clamp((limit - hp) / Math.max(limit, 1.0), 0.0, 1.0);
        pulsePhase += event.frameTime * pulseSpeed.get();
        double pulse = pulseSpeed.get() > 0.0 ? (0.72 + 0.28 * Math.sin(pulsePhase)) : 1.0;

        SettingColor base = color.get();
        int alpha = (int) Math.clamp(base.a * severity * pulse, 0, 255);
        if (alpha <= 1) return;

        edgeColor.set(base.r, base.g, base.b, alpha);
        clearColor.set(base.r, base.g, base.b, 0);

        double w = event.screenWidth;
        double h = event.screenHeight;
        double bx = w * borderWidth.get();
        double by = h * borderWidth.get();

        Renderer2D.COLOR.begin();
        // Top
        Renderer2D.COLOR.quad(0, 0, w, by, edgeColor, edgeColor, clearColor, clearColor);
        // Bottom
        Renderer2D.COLOR.quad(0, h - by, w, by, clearColor, clearColor, edgeColor, edgeColor);
        // Left
        Renderer2D.COLOR.quad(0, 0, bx, h, edgeColor, clearColor, clearColor, edgeColor);
        // Right
        Renderer2D.COLOR.quad(w - bx, 0, bx, h, clearColor, edgeColor, edgeColor, clearColor);
        Renderer2D.COLOR.render();
    }
}
