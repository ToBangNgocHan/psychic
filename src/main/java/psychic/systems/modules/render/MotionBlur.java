/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Motion blur shader adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import psychic.events.game.GameJoinedEvent;
import psychic.events.game.OpenScreenEvent;
import psychic.settings.DoubleSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.postprocess.ScreenPostProcessor;

public class MotionBlur extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Double> strength = sgGeneral.add(new DoubleSetting.Builder()
        .name("strength")
        .description("Frame retention amount for motion blur accumulation.")
        .defaultValue(0.45)
        .range(0.05, 0.85)
        .sliderRange(0.1, 0.8)
        .decimalPlaces(2)
        .build()
    );

    public MotionBlur() {
        super(Categories.Render, "motion-blur", "Smooth frame-accumulation motion blur with interleaved gradient noise dithering.", "blur");
    }

    @Override
    public void onActivate() {
        ScreenPostProcessor.invalidateHistory();
    }

    @Override
    public void onDeactivate() {
        ScreenPostProcessor.invalidateHistory();
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        ScreenPostProcessor.invalidateHistory();
    }

    @EventHandler
    private void onOpenScreen(OpenScreenEvent event) {
        if (event.screen != null) {
            ScreenPostProcessor.invalidateHistory();
        }
    }
}
