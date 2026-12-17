/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's LagReducer module.
 */

package psychic.systems.modules.misc;

import psychic.settings.IntSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class LagReducer extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Integer> unfocusedFps = sgGeneral.add(new IntSetting.Builder()
        .name("unfocused-fps")
        .description("Maximum FPS when the Minecraft window is unfocused to save CPU/GPU.")
        .defaultValue(15)
        .range(1, 60)
        .sliderRange(5, 30)
        .build()
    );

    public LagReducer() {
        super(Categories.Misc, "lag-reducer", "Limits FPS while Minecraft is unfocused to reduce CPU/GPU usage.", "unfocused-fps");
    }

    @Override
    public String getInfoString() {
        return unfocusedFps.get() + " FPS";
    }
}
