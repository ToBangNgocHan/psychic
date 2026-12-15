/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render;

import psychic.events.game.ChangePerspectiveEvent;
import psychic.events.meteor.MouseScrollEvent;
import psychic.events.render.GetFovEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.CameraType;
import com.mojang.blaze3d.platform.InputConstants;

public class CameraTweaks extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgScrolling = settings.createGroup("Scrolling");
    private final SettingGroup sgFov = settings.createGroup("FOV");

    // General

    private final Setting<Boolean> clip = sgGeneral.add(new BoolSetting.Builder()
        .name("clip")
        .description("Allows the camera to clip through blocks.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> cameraDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("camera-distance")
        .description("The distance the third person camera is from the player.")
        .defaultValue(4)
        .min(0)
        .onChanged(value -> distance = value)
        .build()
    );

    // Scrolling

    private final Setting<Boolean> scrollingEnabled = sgScrolling.add(new BoolSetting.Builder()
        .name("scrolling")
        .description("Allows you to scroll to change camera distance.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Keybind> scrollKeybind = sgScrolling.add(new KeybindSetting.Builder()
        .name("bind")
        .description("Binds camera distance scrolling to a key.")
        .visible(scrollingEnabled::get)
        .defaultValue(Keybind.fromKey(InputConstants.KEY_LALT))
        .build()
    );

    private final Setting<Double> scrollSensitivity = sgScrolling.add(new DoubleSetting.Builder()
        .name("sensitivity")
        .description("Sensitivity of the scroll wheel when changing the cameras distance.")
        .visible(scrollingEnabled::get)
        .defaultValue(1)
        .min(0.01)
        .build()
    );

    // FOV

    private final Setting<Boolean> customFov = sgFov.add(new BoolSetting.Builder()
        .name("custom-fov")
        .description("Overrides the camera FOV with a custom value.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> fovValue = sgFov.add(new DoubleSetting.Builder()
        .name("fov")
        .description("Custom field of view.")
        .defaultValue(105)
        .range(30, 160)
        .sliderRange(60, 140)
        .visible(customFov::get)
        .build()
    );

    public double distance;

    public CameraTweaks() {
        super(Categories.Render, "camera", "Allows modification of the third person camera.", "camera-tweaks");
    }

    @Override
    public void onActivate() {
        distance = cameraDistance.get();
    }

    @EventHandler
    private void onPerspectiveChanged(ChangePerspectiveEvent event) {
        distance = cameraDistance.get();
    }

    @EventHandler
    private void onMouseScroll(MouseScrollEvent event) {
        if (mc.options.getCameraType() == CameraType.FIRST_PERSON || mc.gui.screen() != null || !scrollingEnabled.get() || (scrollKeybind.get().isSet() && !scrollKeybind.get().isPressed()))
            return;

        if (scrollSensitivity.get() > 0) {
            distance -= event.value * 0.25 * (scrollSensitivity.get() * distance);

            event.cancel();
        }
    }

    @EventHandler
    private void onGetFov(GetFovEvent event) {
        if (customFov.get()) {
            event.fov = fovValue.get().floatValue();
        }
    }

    public boolean clip() {
        return isActive() && clip.get();
    }
}
