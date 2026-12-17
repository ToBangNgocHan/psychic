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

public class CustomCrosshair extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Style> style = sgGeneral.add(new EnumSetting.Builder<Style>()
        .name("style")
        .description("Crosshair shape.")
        .defaultValue(Style.Cross)
        .build()
    );

    private final Setting<Double> length = sgGeneral.add(new DoubleSetting.Builder()
        .name("length")
        .description("Arm length in pixels.")
        .defaultValue(6.0)
        .range(1.0, 24.0)
        .sliderRange(2.0, 16.0)
        .visible(() -> style.get() != Style.Dot)
        .build()
    );

    private final Setting<Double> thickness = sgGeneral.add(new DoubleSetting.Builder()
        .name("thickness")
        .description("Line thickness in pixels.")
        .defaultValue(2.0)
        .range(1.0, 6.0)
        .sliderRange(1.0, 4.0)
        .build()
    );

    private final Setting<Double> gap = sgGeneral.add(new DoubleSetting.Builder()
        .name("gap")
        .description("Center gap in pixels.")
        .defaultValue(3.0)
        .range(0.0, 16.0)
        .sliderRange(0.0, 10.0)
        .visible(() -> style.get() != Style.Dot)
        .build()
    );

    private final Setting<Boolean> centerDot = sgGeneral.add(new BoolSetting.Builder()
        .name("center-dot")
        .description("Draws a dot at the exact center.")
        .defaultValue(true)
        .visible(() -> style.get() != Style.Dot)
        .build()
    );

    private final Setting<Boolean> dynamicSpread = sgGeneral.add(new BoolSetting.Builder()
        .name("dynamic-spread")
        .description("Expands gap smoothly based on attack cooldown and movement.")
        .defaultValue(true)
        .visible(() -> style.get() != Style.Dot)
        .build()
    );

    private final Setting<Boolean> outline = sgGeneral.add(new BoolSetting.Builder()
        .name("outline")
        .description("Draws a dark 1px outline for readability against bright skies.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Crosshair color.")
        .defaultValue(new SettingColor(255, 255, 255, 235))
        .build()
    );

    private final Setting<SettingColor> outlineColor = sgGeneral.add(new ColorSetting.Builder()
        .name("outline-color")
        .description("Outline color.")
        .defaultValue(new SettingColor(0, 0, 0, 190))
        .visible(outline::get)
        .build()
    );

    private double smoothedSpread;

    public CustomCrosshair() {
        super(Categories.Render, "crosshair", "Replaces the vanilla crosshair with a customizable crisp HUD crosshair.", "custom-crosshair");
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (mc.player == null || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden || mc.gui.screen() != null) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;

        double cx = event.screenWidth / 2.0;
        double cy = event.screenHeight / 2.0;

        double targetSpread = 0.0;
        if (dynamicSpread.get()) {
            float cooldown = 1.0f - mc.player.getAttackStrengthScale(0.0f);
            double speed = Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z);
            targetSpread = cooldown * 5.5 + Math.min(speed * 10.0, 3.5);
        }
        smoothedSpread += (targetSpread - smoothedSpread) * Math.min(1.0, event.frameTime * 18.0);

        double t = thickness.get();
        double halfT = t / 2.0;
        double len = length.get();
        double g = gap.get() + smoothedSpread;
        Color fg = color.get();
        Color bg = outlineColor.get();
        boolean drawOutline = outline.get();

        Renderer2D.COLOR.begin();

        switch (style.get()) {
            case Dot -> drawRect(cx - halfT, cy - halfT, t, t, fg, bg, drawOutline);
            case Cross -> {
                drawRect(cx - g - len, cy - halfT, len, t, fg, bg, drawOutline); // Left
                drawRect(cx + g, cy - halfT, len, t, fg, bg, drawOutline);       // Right
                drawRect(cx - halfT, cy - g - len, t, len, fg, bg, drawOutline); // Top
                drawRect(cx - halfT, cy + g, t, len, fg, bg, drawOutline);       // Bottom
                if (centerDot.get()) drawRect(cx - halfT, cy - halfT, t, t, fg, bg, drawOutline);
            }
            case TShape -> {
                drawRect(cx - g - len, cy - halfT, len, t, fg, bg, drawOutline); // Left
                drawRect(cx + g, cy - halfT, len, t, fg, bg, drawOutline);       // Right
                drawRect(cx - halfT, cy + g, t, len, fg, bg, drawOutline);       // Bottom
                if (centerDot.get()) drawRect(cx - halfT, cy - halfT, t, t, fg, bg, drawOutline);
            }
            case Circle -> {
                double radius = g + len * 0.6;
                int segments = 24;
                for (int i = 0; i < segments; i++) {
                    double a0 = (Math.PI * 2.0 * i) / segments;
                    double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
                    Renderer2D.COLOR.line(
                        cx + Math.cos(a0) * radius, cy + Math.sin(a0) * radius,
                        cx + Math.cos(a1) * radius, cy + Math.sin(a1) * radius,
                        fg
                    );
                }
                if (centerDot.get()) drawRect(cx - halfT, cy - halfT, t, t, fg, bg, drawOutline);
            }
        }

        Renderer2D.COLOR.render();
    }

    private void drawRect(double x, double y, double w, double h, Color fg, Color bg, boolean drawOutline) {
        if (drawOutline) {
            Renderer2D.COLOR.quad(x - 1.0, y - 1.0, w + 2.0, h + 2.0, bg);
        }
        Renderer2D.COLOR.quad(x, y, w, h, fg);
    }

    public enum Style {
        Cross,
        TShape,
        Dot,
        Circle
    }
}
