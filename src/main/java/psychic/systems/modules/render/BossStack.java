/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's BossStack module.
 */

package psychic.systems.modules.render;

import psychic.settings.EnumSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class BossStack extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Stack merges duplicate boss bars with an xN counter; Minimize displays only the top bar.")
        .defaultValue(Mode.Stack)
        .build()
    );

    public BossStack() {
        super(Categories.Render, "boss-stack", "Stacks duplicate boss bars cleanly or minimizes them to a single bar to declutter the screen.");
    }

    public enum Mode {
        Stack,
        Minimize
    }
}
