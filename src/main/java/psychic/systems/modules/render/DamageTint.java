/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's DamageTint.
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

public class DamageTint extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> healthThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("health-threshold")
        .description("HP below which the red screen vignette begins to appear.")
        .defaultValue(12.0)
        .range(2.0, 20.0)
        .sliderRange(4.0, 18.0)
        .build()
    );

    private final Setting<Double> maxOpacity = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-opacity")
        .description("Maximum edge opacity at critical health.")
        .defaultValue(0.6)
        .range(0.1, 1.0)
        .sliderRange(0.1, 1.0)
        .build()
    );

    private final Setting<SettingColor> tintColor = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Vignette tint color.")
        .defaultValue(new SettingColor(225, 20, 20, 255))
        .build()
    );

    private final Color edgeColor = new Color();
    private final Color clearColor = new Color();

    public DamageTint() {
        super(Categories.Render, "damage-tint", "Renders a smooth red vignette around the screen edges when your health is low.");
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (mc.player == null) return;

        double hp = mc.player.getHealth();
        double threshold = healthThreshold.get();
        if (hp >= threshold) return;

        double factor = Math.max(0.0, Math.min(1.0, 1.0 - (hp / threshold)));
        int alpha = (int) (factor * maxOpacity.get() * 255.0);
        if (alpha <= 2) return;

        SettingColor c = tintColor.get();
        edgeColor.set(c.r, c.g, c.b, alpha);
        clearColor.set(c.r, c.g, c.b, 0);

        double w = event.screenWidth;
        double h = event.screenHeight;
        double band = Math.min(w, h) * 0.22;

        Renderer2D.COLOR.begin();
        // Top edge
        Renderer2D.COLOR.quad(0, 0, w, band, edgeColor, edgeColor, clearColor, clearColor);
        // Bottom edge
        Renderer2D.COLOR.quad(0, h - band, w, band, clearColor, clearColor, edgeColor, edgeColor);
        // Left edge
        Renderer2D.COLOR.quad(0, 0, band, h, edgeColor, clearColor, clearColor, edgeColor);
        // Right edge
        Renderer2D.COLOR.quad(w - band, 0, band, h, clearColor, edgeColor, edgeColor, clearColor);
        Renderer2D.COLOR.render();
    }
}
