/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.commands.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import psychic.commands.Command;
import psychic.commands.arguments.ModuleArgumentType;
import psychic.systems.config.ConfigManager;
import psychic.systems.config.ConfigShareCodec;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Module;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

import java.util.List;
import java.util.Map;

public class ConfigCommand extends Command {
    public ConfigCommand() {
        super("config", "Saves and loads unified Psychic config from files, profiles, URLs, or clipboard.", "cfg");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        // .config save [name]
        builder.then(literal("save")
            .executes(_ -> {
                ConfigManager.save();
                info("Saved config to (highlight)%s(default).", ConfigManager.CONFIG_FILE.getName());
                return SINGLE_SUCCESS;
            })
            .then(argument("name", StringArgumentType.greedyString()).executes(context -> {
                String name = StringArgumentType.getString(context, "name");
                if (ConfigManager.saveProfile(name)) {
                    info("Saved config profile (highlight)%s(default).", name);
                } else {
                    error("Failed to save config profile (highlight)%s(default).", name);
                }
                return SINGLE_SUCCESS;
            }))
        );

        // .config load <name|path|url|clipboard>
        builder.then(literal("load")
            .executes(_ -> {
                ConfigManager.load();
                info("Reloaded default (highlight)%s(default).", ConfigManager.CONFIG_FILE.getName());
                return SINGLE_SUCCESS;
            })
            .then(argument("source", StringArgumentType.greedyString())
                .suggests((_, suggestionsBuilder) -> {
                    suggestionsBuilder.suggest("clipboard");
                    for (String profile : ConfigManager.listProfiles()) {
                        suggestionsBuilder.suggest(profile);
                    }
                    return suggestionsBuilder.buildFuture();
                })
                .executes(context -> {
                    String source = StringArgumentType.getString(context, "source");
                    if (source.startsWith("http://") || source.startsWith("https://")) {
                        info("Downloading config from (highlight)%s(default)...", source);
                    }

                    ConfigManager.loadFromSource(source, result -> {
                        if (result.success()) {
                            info("Loaded config from (highlight)%s(default) (friends.json preserved).", result.message());
                        } else {
                            error("%s", result.message());
                        }
                    });
                    return SINGLE_SUCCESS;
                })
            )
        );

        // .config list
        builder.then(literal("list").executes(_ -> {
            List<String> profiles = ConfigManager.listProfiles();
            if (profiles.isEmpty()) {
                info("No saved config profiles in (highlight)configs/(default).");
            } else {
                info("Saved configs (%d): (highlight)%s(default)", profiles.size(), String.join(", ", profiles));
            }
            return SINGLE_SUCCESS;
        }));

        // .config delete <name>
        builder.then(literal("delete")
            .then(argument("name", StringArgumentType.greedyString())
                .suggests((_, suggestionsBuilder) -> {
                    for (String profile : ConfigManager.listProfiles()) {
                        suggestionsBuilder.suggest(profile);
                    }
                    return suggestionsBuilder.buildFuture();
                })
                .executes(context -> {
                    String name = StringArgumentType.getString(context, "name");
                    if (ConfigManager.deleteProfile(name)) {
                        info("Deleted config profile (highlight)%s(default).", name);
                    } else {
                        error("Config profile (highlight)%s(default) not found.", name);
                    }
                    return SINGLE_SUCCESS;
                })
            )
        );

        // .config copy / paste
        builder.then(literal("copy").executes(_ -> {
            if (ConfigManager.copyToClipboard()) {
                info("Copied unified config JSON to clipboard.");
            } else {
                error("Failed to copy config to clipboard.");
            }
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("paste").executes(_ -> {
            String clip = mc.keyboardHandler.getClipboard();
            if (clip != null && ConfigShareCodec.isModuleCode(clip.trim())) {
                ConfigManager.LoadResult res = ConfigManager.applyModuleShareCode(null, clip.trim());
                if (res.success()) info("Imported module settings for (highlight)%s(default).", res.message());
                else error("%s", res.message());
                return SINGLE_SUCCESS;
            }
            if (ConfigManager.loadFromClipboard()) {
                info("Loaded unified config from clipboard (friends.json preserved).");
            } else {
                error("Clipboard does not contain valid Psychic config JSON or share code.");
            }
            return SINGLE_SUCCESS;
        }));

        // .config share (compact PSYCHIC1:... profile code)
        builder.then(literal("share").executes(_ -> {
            String code = ConfigManager.toShareCode();
            if (code != null) {
                mc.keyboardHandler.setClipboard(code);
                info("Copied compact config share code to clipboard ((highlight)%d(default) chars).", code.length());
            } else {
                error("Failed to generate config share code.");
            }
            return SINGLE_SUCCESS;
        }));

        // .config import <code> (accepts PSYCHIC1:... or PSYCHICM1:...)
        builder.then(literal("import")
            .then(argument("code", StringArgumentType.greedyString()).executes(context -> {
                String code = StringArgumentType.getString(context, "code").trim();
                ConfigManager.loadFromSource(code, result -> {
                    if (result.success()) {
                        info("Imported config from (highlight)%s(default).", result.message());
                    } else {
                        error("%s", result.message());
                    }
                });
                return SINGLE_SUCCESS;
            }))
        );

        // .config module-copy <module>
        builder.then(literal("module-copy")
            .then(argument("module", ModuleArgumentType.create()).executes(context -> {
                Module module = ModuleArgumentType.get(context);
                if (ConfigManager.copyModuleShareCode(module)) {
                    info("Copied compact share code for (highlight)%s(default) to clipboard.", module.title);
                } else {
                    error("Failed to copy share code for (highlight)%s(default).", module.title);
                }
                return SINGLE_SUCCESS;
            }))
        );

        // .config module-paste [module]
        builder.then(literal("module-paste")
            .executes(_ -> {
                String clip = mc.keyboardHandler.getClipboard();
                ConfigManager.LoadResult res = ConfigManager.applyModuleShareCode(null, clip != null ? clip : "");
                if (res.success()) info("Imported module share code into (highlight)%s(default).", res.message());
                else error("%s", res.message());
                return SINGLE_SUCCESS;
            })
            .then(argument("module", ModuleArgumentType.create()).executes(context -> {
                Module module = ModuleArgumentType.get(context);
                String clip = mc.keyboardHandler.getClipboard();
                ConfigManager.LoadResult res = ConfigManager.applyModuleShareCode(module, clip != null ? clip : "");
                if (res.success()) info("Imported module share code into (highlight)%s(default).", res.message());
                else error("%s", res.message());
                return SINGLE_SUCCESS;
            }))
        );

        // .config legit (one-click closet/legit tuning preset)
        builder.then(literal("legit").executes(_ -> {
            ConfigManager.applyLegitPreset();
            info("Applied (highlight)Legit / Closet(default) preset across core modules and saved (highlight)config.json(default).");
            return SINGLE_SUCCESS;
        }));

        // .config path
        builder.then(literal("path").executes(_ -> {
            info("Config: (highlight)%s(default)", ConfigManager.CONFIG_FILE.getAbsolutePath());
            info("Profiles: (highlight)%s(default)", ConfigManager.CONFIGS_FOLDER.getAbsolutePath());
            info("Friends: (highlight)%s(default)", Friends.FILE.getAbsolutePath());
            return SINGLE_SUCCESS;
        }));

        // LiquidBounce-style AutoConfig server bindings
        // .config bind <source> (binds current server) | .config bind <server> <source>
        builder.then(literal("bind")
            .then(argument("first", StringArgumentType.string())
                .suggests((_, suggestionsBuilder) -> {
                    for (String profile : ConfigManager.listProfiles()) suggestionsBuilder.suggest(profile);
                    String current = ConfigManager.getCurrentServerAddress();
                    if (current != null) suggestionsBuilder.suggest(current);
                    return suggestionsBuilder.buildFuture();
                })
                .executes(context -> {
                    String source = StringArgumentType.getString(context, "first");
                    String current = ConfigManager.getCurrentServerAddress();
                    if (current == null) {
                        error("Not connected to a multiplayer server. Use: .config bind <server> <source>");
                        return SINGLE_SUCCESS;
                    }
                    ConfigManager.bindServer(current, source);
                    info("Bound server (highlight)%s(default) -> (highlight)%s(default).", current, source);
                    return SINGLE_SUCCESS;
                })
                .then(argument("source", StringArgumentType.greedyString())
                    .suggests((_, suggestionsBuilder) -> {
                        for (String profile : ConfigManager.listProfiles()) suggestionsBuilder.suggest(profile);
                        return suggestionsBuilder.buildFuture();
                    })
                    .executes(context -> {
                        String server = StringArgumentType.getString(context, "first");
                        String source = StringArgumentType.getString(context, "source");
                        ConfigManager.bindServer(server, source);
                        info("Bound server (highlight)%s(default) -> (highlight)%s(default).", server, source);
                        return SINGLE_SUCCESS;
                    })
                )
            )
        );

        // .config unbind [server]
        builder.then(literal("unbind")
            .executes(_ -> {
                String current = ConfigManager.getCurrentServerAddress();
                if (current == null) {
                    error("Not connected to a multiplayer server. Use: .config unbind <server>");
                    return SINGLE_SUCCESS;
                }
                if (ConfigManager.unbindServer(current)) {
                    info("Unbound AutoConfig for (highlight)%s(default).", current);
                } else {
                    error("No AutoConfig binding found for (highlight)%s(default).", current);
                }
                return SINGLE_SUCCESS;
            })
            .then(argument("server", StringArgumentType.greedyString())
                .suggests((_, suggestionsBuilder) -> {
                    for (String host : ConfigManager.getServerBindings().keySet()) suggestionsBuilder.suggest(host);
                    return suggestionsBuilder.buildFuture();
                })
                .executes(context -> {
                    String server = StringArgumentType.getString(context, "server");
                    if (ConfigManager.unbindServer(server)) {
                        info("Unbound AutoConfig for (highlight)%s(default).", server);
                    } else {
                        error("No AutoConfig binding found for (highlight)%s(default).", server);
                    }
                    return SINGLE_SUCCESS;
                })
            )
        );

        // .config bindings
        builder.then(literal("bindings").executes(_ -> {
            Map<String, String> bindings = ConfigManager.getServerBindings();
            if (bindings.isEmpty()) {
                info("No server AutoConfig bindings configured.");
            } else {
                info("Server AutoConfig bindings (%d):", bindings.size());
                for (Map.Entry<String, String> entry : bindings.entrySet()) {
                    info("  (highlight)%s(default) -> (highlight)%s(default)", entry.getKey(), entry.getValue());
                }
            }
            return SINGLE_SUCCESS;
        }));
    }
}
