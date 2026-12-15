/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.gui.tabs.builtin;

import com.google.gson.JsonParser;
import psychic.gui.GuiTheme;
import psychic.gui.tabs.Tab;
import psychic.gui.tabs.TabScreen;
import psychic.gui.tabs.WindowTabScreen;
import psychic.gui.widgets.containers.WHorizontalList;
import psychic.gui.widgets.containers.WTable;
import psychic.gui.widgets.input.WTextBox;
import psychic.gui.widgets.pressable.WMinus;
import psychic.gui.widgets.pressable.WPlus;
import psychic.systems.friends.Friend;
import psychic.systems.friends.Friends;
import psychic.utils.misc.NbtUtils;
import psychic.utils.network.MeteorExecutor;
import net.minecraft.client.gui.screens.Screen;

import static psychic.Psychic.mc;

public class FriendsTab extends Tab {
    public FriendsTab() {
        super("Friends");
    }

    @Override
    public TabScreen createScreen(GuiTheme theme) {
        return new FriendsScreen(theme, this);
    }

    @Override
    public boolean isScreen(Screen screen) {
        return screen instanceof FriendsScreen;
    }

    private static class FriendsScreen extends WindowTabScreen {
        public FriendsScreen(GuiTheme theme, Tab tab) {
            super(theme, tab);
        }

        @Override
        public void initWidgets() {
            WTable table = add(theme.table()).expandX().minWidth(400).widget();
            initTable(table);

            add(theme.horizontalSeparator()).expandX();

            // New
            WHorizontalList list = add(theme.horizontalList()).expandX().widget();

            WTextBox nameW = list.add(theme.textBox("", (_, c) -> c != ' ')).expandX().widget();
            nameW.setFocused(true);

            WPlus add = list.add(theme.plus()).widget();
            add.action = () -> {
                String name = nameW.get().trim();
                Friend friend = new Friend(name);

                if (Friends.get().add(friend)) {
                    nameW.set("");
                    initTable(table);
                    nameW.setFocused(true);

                    MeteorExecutor.execute(() -> {
                        friend.updateInfo();
                        mc.execute(() -> {
                            initTable(table);
                            nameW.setFocused(true);
                        });
                    });
                }
            };

            enterAction = add.action;
        }

        private void initTable(WTable table) {
            table.clear();
            if (Friends.get().isEmpty()) return;

            Friends.get().forEach(friend ->
                MeteorExecutor.execute(() -> {
                    if (friend.headTextureNeedsUpdate()) {
                        friend.updateInfo();
                    }
                })
            );

            for (Friend friend : Friends.get()) {
                table.add(theme.texture(32, 32, friend.getHead().needsRotate() ? 90 : 0, friend.getHead()));
                table.add(theme.label(friend.getName()));

                WMinus remove = table.add(theme.minus()).expandCellX().right().widget();
                remove.action = () -> {
                    Friends.get().remove(friend);
                    initTable(table);
                };

                table.row();
            }
        }

        @Override
        public boolean toClipboard() {
            mc.keyboardHandler.setClipboard(NbtUtils.GSON.toJson(Friends.get().toJson()));
            return true;
        }

        @Override
        public boolean fromClipboard() {
            String content = mc.keyboardHandler.getClipboard().trim();
            if (content.startsWith("[") || content.startsWith("{")) {
                try {
                    Friends.get().fromJson(JsonParser.parseString(content));
                    Friends.get().save();
                    reload();
                    return true;
                } catch (Exception _) {
                    return false;
                }
            }
            return NbtUtils.fromClipboard(Friends.get());
        }
    }
}
