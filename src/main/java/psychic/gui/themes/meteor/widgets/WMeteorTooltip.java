/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.gui.themes.meteor.widgets;

import psychic.gui.renderer.GuiRenderer;
import psychic.gui.themes.meteor.MeteorWidget;
import psychic.gui.widgets.WTooltip;
import psychic.renderer.text.TextRenderer;
import psychic.renderer.text.VanillaTextRenderer;

public class WMeteorTooltip extends WTooltip implements MeteorWidget {
    public WMeteorTooltip(String text) {
        super(text);
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (TextRenderer.get() == VanillaTextRenderer.INSTANCE) {
            renderer.fill(this, theme().backgroundColor.get());
        } else {
            renderer.quad(this, theme().backgroundColor.get());
        }
    }
}
