/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's KeyBinds HUD.
 */

package psychic.systems.hud.elements;

import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.List;

public class KeybindsHud extends HudElement {
    public static final HudElementInfo<KeybindsHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "keybinds",
        "Displays all bound modules and their active states.",
        KeybindsHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> onlyActive = sgGeneral.add(new BoolSetting.Builder()
        .name("only-active")
        .description("Only displays bound modules that are currently enabled.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of the Keybinds HUD.")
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

    private final Setting<SettingColor> headerColor = sgGeneral.add(new ColorSetting.Builder()
        .name("header-color")
        .description("Title color.")
        .defaultValue(new SettingColor(135, 95, 255, 255))
        .build()
    );

    private final Setting<SettingColor> activeColor = sgGeneral.add(new ColorSetting.Builder()
        .name("active-color")
        .description("Text color for enabled modules.")
        .defaultValue(new SettingColor(245, 245, 250, 255))
        .build()
    );

    private final Setting<SettingColor> inactiveColor = sgGeneral.add(new ColorSetting.Builder()
        .name("inactive-color")
        .description("Text color for disabled modules.")
        .defaultValue(new SettingColor(145, 150, 160, 220))
        .build()
    );

    public KeybindsHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        List<Module> bound = new ArrayList<>();
        for (Module module : Modules.get().getAll()) {
            if (!module.keybind.isSet()) continue;
            if (onlyActive.get() && !module.isActive()) continue;
            bound.add(module);
        }

        double s = scale.get();
        double pad = 6 * s;
        double lineH = renderer.textHeight(true, s * 0.85) + 3 * s;

        String title = "Keybinds";
        double maxWidth = renderer.textWidth(title, true, s * 0.9) + pad * 2;
        for (Module m : bound) {
            String bindText = "[" + m.keybind + "]";
            double rowW = renderer.textWidth(m.title, true, s * 0.85) + renderer.textWidth(bindText, true, s * 0.85) + 18 * s + pad * 2;
            if (rowW > maxWidth) maxWidth = rowW;
        }
        maxWidth = Math.max(maxWidth, 95 * s);

        double headerH = renderer.textHeight(true, s * 0.9) + 6 * s;
        double bodyH = bound.isEmpty() ? (isInEditor() ? lineH : 0) : bound.size() * lineH + 4 * s;
        double totalH = headerH + bodyH;
        setSize(maxWidth, totalH);

        renderer.quad(x, y, maxWidth, totalH, backgroundColor.get());
        renderer.quad(x, y, maxWidth, 2 * s, headerColor.get());

        double titleW = renderer.textWidth(title, true, s * 0.9);
        renderer.text(title, x + (maxWidth - titleW) / 2.0, y + 4 * s, headerColor.get(), true, s * 0.9);

        if (bound.isEmpty()) {
            if (isInEditor()) {
                renderer.text("KillAura", x + pad, y + headerH + 1 * s, activeColor.get(), true, s * 0.85);
                String sample = "[R]";
                renderer.text(sample, x + maxWidth - pad - renderer.textWidth(sample, true, s * 0.85), y + headerH + 1 * s, activeColor.get(), true, s * 0.85);
            }
            return;
        }

        double curY = y + headerH + 2 * s;
        for (Module m : bound) {
            SettingColor col = m.isActive() ? activeColor.get() : inactiveColor.get();
            String bindStr = "[" + m.keybind + "]";
            double bindW = renderer.textWidth(bindStr, true, s * 0.85);

            renderer.text(m.title, x + pad, curY, col, true, s * 0.85);
            renderer.text(bindStr, x + maxWidth - pad - bindW, curY, col, true, s * 0.85);
            curY += lineH;
        }
    }
}
