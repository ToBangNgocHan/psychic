/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.gui;

import psychic.Psychic;
import psychic.gui.themes.meteor.MeteorGuiTheme;
import psychic.systems.config.ConfigManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;

public class GuiThemes {
    private static final File LEGACY_FOLDER = new File(Psychic.FOLDER, "gui");
    private static final File LEGACY_THEMES_FOLDER = new File(LEGACY_FOLDER, "themes");
    private static final File LEGACY_FILE = new File(LEGACY_FOLDER, "gui.nbt");

    private static final List<GuiTheme> themes = new ArrayList<>();
    private static GuiTheme theme;

    private GuiThemes() {
    }

    public static void init() {
        add(new MeteorGuiTheme());
    }

    public static void postInit() {
        if (theme == null) select("Psychic");
    }

    public static void add(GuiTheme theme) {
        for (ListIterator<GuiTheme> it = themes.listIterator(); it.hasNext(); ) {
            if (it.next().name.equals(theme.name)) {
                // Replace the old one with same name
                it.set(theme);

                Psychic.LOG.error("Theme with the name '{}' has already been added.", theme.name);
                return;
            }
        }

        themes.add(theme);
    }

    public static void select(String name) {
        for (GuiTheme t : themes) {
            if (t.name.equals(name)) {
                GuiThemes.theme = t;
                return;
            }
        }
    }

    public static GuiTheme get() {
        return theme;
    }

    public static String[] getNames() {
        String[] names = new String[themes.size()];

        for (int i = 0; i < themes.size(); i++) {
            names[i] = themes.get(i).name;
        }

        return names;
    }

    // Unified serialization into config.json

    public static CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();

        if (theme != null) tag.putString("currentTheme", theme.name);

        CompoundTag themesTag = new CompoundTag();
        for (GuiTheme t : themes) {
            CompoundTag tTag = t.toTag();
            if (tTag != null) themesTag.put(t.name, tTag);
        }
        tag.put("themes", themesTag);

        return tag;
    }

    public static void fromTag(CompoundTag tag) {
        if (tag == null) return;

        if (tag.contains("themes")) {
            CompoundTag themesTag = tag.getCompoundOrEmpty("themes");
            for (GuiTheme t : themes) {
                if (themesTag.contains(t.name)) {
                    t.fromTag(themesTag.getCompoundOrEmpty(t.name));
                }
            }
        }

        String current = tag.getStringOr("currentTheme", "");
        if (!current.isEmpty()) select(current);
        if (theme == null && !themes.isEmpty()) theme = themes.getFirst();
    }

    public static boolean migrateLegacyNbt() {
        boolean migrated = false;

        for (GuiTheme t : themes) {
            File themeFile = new File(LEGACY_THEMES_FOLDER, t.name + ".nbt");
            if (themeFile.exists()) {
                try {
                    CompoundTag tag = NbtIo.read(themeFile.toPath());
                    if (tag != null) {
                        t.fromTag(tag);
                        migrated = true;
                    }
                } catch (IOException e) {
                    Psychic.LOG.error("Error migrating legacy theme '{}'", t.name, e);
                }
            }
        }

        if (LEGACY_FILE.exists()) {
            try {
                CompoundTag tag = NbtIo.read(LEGACY_FILE.toPath());
                if (tag != null) {
                    select(tag.getStringOr("currentTheme", ""));
                    migrated = true;
                }
            } catch (IOException e) {
                Psychic.LOG.error("Error migrating legacy gui.nbt", e);
            }
        }

        return migrated;
    }

    public static void save() {
        ConfigManager.save();
    }
}
