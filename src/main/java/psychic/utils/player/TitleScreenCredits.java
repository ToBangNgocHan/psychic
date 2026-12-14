/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.utils.player;

import psychic.Psychic;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

import static psychic.Psychic.mc;

public class TitleScreenCredits {
    private static MutableComponent text;

    private TitleScreenCredits() {
    }

    private static void init() {
        text = Component.empty();
        text.append(Component.literal(Psychic.NAME).withStyle(style -> style.withColor(Psychic.COLOR.getPacked())));

        List<String> authors = Psychic.MOD_META.getAuthors().stream().map(Person::getName).toList();
        if (!authors.isEmpty()) {
            text.append(Component.literal(" by ").withStyle(ChatFormatting.GRAY));
            for (int i = 0; i < authors.size(); i++) {
                if (i > 0) {
                    text.append(Component.literal(i == authors.size() - 1 ? " & " : ", ").withStyle(ChatFormatting.GRAY));
                }
                text.append(Component.literal(authors.get(i)).withStyle(ChatFormatting.WHITE));
            }
        }
    }

    public static void render(GuiGraphicsExtractor graphics) {
        if (text == null) init();

        int x = mc.gui.screen().width - 3 - mc.font.width(text);
        graphics.text(mc.font, text, x, 3, -1);
    }
}
