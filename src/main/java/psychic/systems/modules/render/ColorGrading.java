/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Shader and color-grading parameters adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.render;

import psychic.gui.GuiTheme;
import psychic.gui.widgets.WWidget;
import psychic.gui.widgets.containers.WHorizontalList;
import psychic.gui.widgets.pressable.WButton;
import psychic.settings.DoubleSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class ColorGrading extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Double> exposure = sgGeneral.add(new DoubleSetting.Builder()
        .name("exposure")
        .description("Global brightness multiplier.")
        .defaultValue(1.04)
        .range(0.5, 2.0)
        .sliderRange(0.7, 1.5)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<Double> vibrance = sgGeneral.add(new DoubleSetting.Builder()
        .name("vibrance")
        .description("Boosts muted colors while preserving already-saturated tones.")
        .defaultValue(0.28)
        .range(-1.0, 1.5)
        .sliderRange(-0.5, 1.0)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<Double> contrast = sgGeneral.add(new DoubleSetting.Builder()
        .name("contrast")
        .description("Contrast curve around mid-gray.")
        .defaultValue(1.06)
        .range(0.5, 2.0)
        .sliderRange(0.75, 1.5)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<Double> warmth = sgGeneral.add(new DoubleSetting.Builder()
        .name("warmth")
        .description("Shifts color temperature toward warm (+) or cool (-).")
        .defaultValue(0.10)
        .range(-1.5, 1.5)
        .sliderRange(-1.0, 1.0)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<Double> vignette = sgGeneral.add(new DoubleSetting.Builder()
        .name("vignette")
        .description("Subtle darkening around screen corners.")
        .defaultValue(0.18)
        .range(0.0, 1.0)
        .sliderRange(0.0, 0.8)
        .decimalPlaces(2)
        .build()
    );

    public ColorGrading() {
        super(Categories.Render, "color-grading", "Real-time post-processing color grading (vibrance, contrast, warmth, vignette).", "grading");
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WHorizontalList row = theme.horizontalList();

        WButton vibrant = row.add(theme.button("Vibrant")).expandX().widget();
        vibrant.action = () -> applyPreset(1.05, 0.45, 1.08, 0.05, 0.12);

        WButton sunset = row.add(theme.button("Warm")).expandX().widget();
        sunset.action = () -> applyPreset(1.04, 0.25, 1.10, 0.48, 0.28);

        WButton cinema = row.add(theme.button("Cinema")).expandX().widget();
        cinema.action = () -> applyPreset(0.96, 0.15, 1.18, -0.18, 0.42);

        WButton reset = row.add(theme.button("Neutral")).expandX().widget();
        reset.action = () -> applyPreset(1.0, 0.0, 1.0, 0.0, 0.0);

        return row;
    }

    private void applyPreset(double exp, double vib, double con, double warm, double vig) {
        exposure.set(exp);
        vibrance.set(vib);
        contrast.set(con);
        warmth.set(warm);
        vignette.set(vig);
    }
}
