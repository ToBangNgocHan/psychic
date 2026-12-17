/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's TridentBoostModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.movement;

import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class TridentBoost extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Double> multiplier = sgGeneral.add(new DoubleSetting.Builder()
        .name("multiplier")
        .description("Launch velocity multiplier when using a Riptide trident.")
        .defaultValue(1.8)
        .range(0.5, 5.0)
        .sliderRange(1.0, 3.5)
        .decimalPlaces(2)
        .build()
    );

    public final Setting<Boolean> allowOutOfWater = sgGeneral.add(new BoolSetting.Builder()
        .name("allow-out-of-water")
        .description("Allows activating Riptide even when dry (outside water or rain).")
        .defaultValue(true)
        .build()
    );

    public TridentBoost() {
        super(Categories.Movement, "trident-boost", "Multiplies Riptide trident launch speed and optionally allows launching out of water.", "riptide");
    }

    @Override
    public String getInfoString() {
        return String.format("%.1fx", multiplier.get());
    }
}
