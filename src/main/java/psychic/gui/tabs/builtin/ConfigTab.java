/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.gui.tabs.builtin;

import psychic.gui.GuiTheme;
import psychic.gui.tabs.Tab;
import psychic.gui.tabs.TabScreen;
import psychic.gui.tabs.WindowTabScreen;
import psychic.gui.widgets.containers.WHorizontalList;
import psychic.gui.widgets.input.WTextBox;
import psychic.gui.widgets.pressable.WButton;
import psychic.settings.Settings;
import psychic.systems.config.Config;
import psychic.systems.config.ConfigManager;
import psychic.utils.player.ChatUtils;
import psychic.utils.render.prompts.YesNoPrompt;
import net.minecraft.client.gui.screens.Screen;

import static psychic.Psychic.mc;

public class ConfigTab extends Tab {
    public ConfigTab() {
        super("Config");
    }

    @Override
    public TabScreen createScreen(GuiTheme theme) {
        return new ConfigScreen(theme, this);
    }

    @Override
    public boolean isScreen(Screen screen) {
        return screen instanceof ConfigScreen;
    }

    public static class ConfigScreen extends WindowTabScreen {
        private final Settings settings;

        public ConfigScreen(GuiTheme theme, Tab tab) {
            super(theme, tab);

            settings = Config.get().settings;
            settings.onActivated();

            onClosed(() -> {
                String prefix = Config.get().prefix.get();

                if (prefix.isBlank()) {
                    YesNoPrompt.create(theme, this.parent)
                        .title("Empty command prefix")
                        .message("You have set your command prefix to nothing.")
                        .message("This WILL prevent you from sending chat messages.")
                        .message("Do you want to reset your prefix back to '.'?")
                        .onYes(() -> Config.get().prefix.set("."))
                        .id("empty-command-prefix")
                        .show();
                } else if (prefix.equals("/")) {
                    YesNoPrompt.create(theme, this.parent)
                        .title("Potential prefix conflict")
                        .message("You have set your command prefix to '/', which is used by minecraft.")
                        .message("This can cause conflict issues between meteor and minecraft commands.")
                        .message("Do you want to reset your prefix to '.'?")
                        .onYes(() -> Config.get().prefix.set("."))
                        .id("minecraft-prefix-conflict")
                        .show();
                } else if (prefix.length() > 7) {
                    YesNoPrompt.create(theme, this.parent)
                        .title("Long command prefix")
                        .message("You have set your command prefix to a very long string.")
                        .message("This means that in order to execute any command, you will need to type %s followed by the command you want to run.", prefix)
                        .message("Do you want to reset your prefix back to '.'?")
                        .onYes(() -> Config.get().prefix.set("."))
                        .id("long-command-prefix")
                        .show();
                }
            });
        }

        @Override
        public void initWidgets() {
            // Unified config actions (save / load from profile, file path, URL, or clipboard)
            WHorizontalList sourceRow = add(theme.horizontalList()).expandX().widget();
            WTextBox sourceBox = sourceRow.add(theme.textBox("", "profile / file path / URL")).expandX().widget();

            WButton loadBtn = sourceRow.add(theme.button("Load")).widget();
            loadBtn.action = () -> {
                String source = sourceBox.get().trim();
                if (source.isEmpty()) {
                    ConfigManager.load();
                    ChatUtils.infoPrefix("Config", "Reloaded config.json.");
                    return;
                }
                ConfigManager.loadFromSource(source, result -> {
                    if (result.success()) ChatUtils.infoPrefix("Config", "Loaded config from %s.", result.message());
                    else ChatUtils.errorPrefix("Config", "%s", result.message());
                });
            };

            WButton saveBtn = sourceRow.add(theme.button("Save")).widget();
            saveBtn.action = () -> {
                String name = sourceBox.get().trim();
                if (name.isEmpty()) {
                    ConfigManager.save();
                    ChatUtils.infoPrefix("Config", "Saved config.json.");
                } else if (ConfigManager.saveProfile(name)) {
                    ChatUtils.infoPrefix("Config", "Saved profile '%s'.", name);
                } else {
                    ChatUtils.errorPrefix("Config", "Failed to save profile '%s'.", name);
                }
            };

            WHorizontalList clipRow = add(theme.horizontalList()).expandX().widget();
            WButton copyCodeBtn = clipRow.add(theme.button("Copy Code")).expandX().widget();
            copyCodeBtn.action = () -> {
                String code = ConfigManager.toShareCode();
                if (code != null) {
                    mc.keyboardHandler.setClipboard(code);
                    ChatUtils.infoPrefix("Config", "Copied compact share code (%d chars) to clipboard.", code.length());
                } else {
                    ChatUtils.errorPrefix("Config", "Failed to generate share code.");
                }
            };

            WButton pasteBtn = clipRow.add(theme.button("Paste")).expandX().widget();
            pasteBtn.action = () -> {
                if (ConfigManager.loadFromClipboard()) ChatUtils.infoPrefix("Config", "Loaded config from clipboard.");
                else ChatUtils.errorPrefix("Config", "Invalid config JSON or share code in clipboard.");
            };

            WButton copyJsonBtn = clipRow.add(theme.button("Copy JSON")).expandX().widget();
            copyJsonBtn.action = () -> {
                if (ConfigManager.copyToClipboard()) ChatUtils.infoPrefix("Config", "Copied unified config JSON to clipboard.");
                else ChatUtils.errorPrefix("Config", "Failed to copy config.");
            };

            WButton legitBtn = clipRow.add(theme.button("Legit Preset")).expandX().widget();
            legitBtn.action = () -> {
                ConfigManager.applyLegitPreset();
                ChatUtils.infoPrefix("Config", "Applied Legit / Closet preset across core modules.");
            };

            add(theme.horizontalSeparator()).expandX();
            add(theme.settings(settings)).expandX();
        }

        @Override
        public void tick() {
            super.tick();

            settings.tick(window, theme);
        }

        @Override
        public boolean toClipboard() {
            return ConfigManager.copyToClipboard();
        }

        @Override
        public boolean fromClipboard() {
            return ConfigManager.loadFromClipboard();
        }
    }
}
