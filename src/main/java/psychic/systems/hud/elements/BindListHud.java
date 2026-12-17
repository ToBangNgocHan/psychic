/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's BindList HUD element.
 */

package psychic.systems.hud.elements;

import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class BindListHud extends HudElement {
    public static final HudElementInfo<BindListHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "bind-list",
        "Lists all modules with assigned keybinds and their live active/inactive states.",
        BindListHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Text scale.")
        .defaultValue(1.0)
        .range(0.6, 2.0)
        .sliderRange(0.75, 1.5)
        .build()
    );

    private final Setting<Boolean> showHeader = sgGeneral.add(new BoolSetting.Builder()
        .name("show-header")
        .description("Displays a 'Keybinds' title header above the list.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyEnabled = sgGeneral.add(new BoolSetting.Builder()
        .name("only-enabled")
        .description("Only lists bound modules that are currently active.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background")
        .description("Panel background color.")
        .defaultValue(new SettingColor(14, 16, 24, 165))
        .build()
    );

    private final Setting<SettingColor> enabledColor = sgColors.add(new ColorSetting.Builder()
        .name("enabled-color")
        .description("Color for enabled bound modules.")
        .defaultValue(new SettingColor(135, 255, 165, 255))
        .build()
    );

    private final Setting<SettingColor> disabledColor = sgColors.add(new ColorSetting.Builder()
        .name("disabled-color")
        .description("Color for inactive bound modules.")
        .defaultValue(new SettingColor(185, 190, 210, 220))
        .build()
    );

    private final Setting<SettingColor> keyColor = sgColors.add(new ColorSetting.Builder()
        .name("key-color")
        .description("Keybind badge text color.")
        .defaultValue(new SettingColor(165, 130, 255, 255))
        .build()
    );

    private final List<Row> rows = new ArrayList<>();

    public BindListHud() {
        super(INFO);
    }

    @Override
    public void tick(HudRenderer renderer) {
        rows.clear();
        Modules modules = Modules.get();
        if (modules != null) {
            for (Module module : modules.getAll()) {
                if (!module.keybind.isSet()) continue;
                if (onlyEnabled.get() && !module.isActive()) continue;
                rows.add(new Row(module.title, "[" + module.keybind + "]", module.isActive()));
            }
            rows.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        }

        if (rows.isEmpty() && isInEditor()) {
            rows.add(new Row("Aura", "[R]", true));
            rows.add(new Row("Crystal", "[C]", false));
            rows.add(new Row("Scaffold", "[G]", true));
        }

        double s = scale.get();
        double lineH = renderer.textHeight(true, s) + 2.0 * s;
        double pad = 5.0 * s;
        double maxW = showHeader.get() ? renderer.textWidth("Keybinds", true, s) : 0.0;

        for (Row row : rows) {
            double rw = renderer.textWidth(row.name + "  " + row.key, true, s);
            if (rw > maxW) maxW = rw;
        }

        int lineCount = rows.size() + (showHeader.get() ? 1 : 0);
        if (lineCount == 0) {
            setSize(0, 0);
            return;
        }
        setSize(maxW + pad * 2.0, lineCount * lineH + pad * 1.6);
    }

    @Override
    public void render(HudRenderer renderer) {
        if (rows.isEmpty() && !showHeader.get()) return;

        double s = scale.get();
        double pad = 5.0 * s;
        double lineH = renderer.textHeight(true, s) + 2.0 * s;
        double w = getWidth();
        double h = getHeight();

        renderer.quad(this.x, this.y, w, h, backgroundColor.get());

        double cy = this.y + pad * 0.8;
        if (showHeader.get()) {
            renderer.text("Keybinds", this.x + pad, cy, Color.WHITE, true, s);
            cy += lineH;
        }

        for (Row row : rows) {
            Color nameCol = row.active ? enabledColor.get() : disabledColor.get();
            renderer.text(row.name, this.x + pad, cy, nameCol, true, s);
            double kw = renderer.textWidth(row.key, true, s);
            renderer.text(row.key, this.x + w - pad - kw, cy, keyColor.get(), true, s);
            cy += lineH;
        }
    }

    private record Row(String name, String key, boolean active) {
    }
}
