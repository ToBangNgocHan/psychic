/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import psychic.Psychic;
import psychic.events.game.GameJoinedEvent;
import psychic.events.game.GameLeftEvent;
import psychic.systems.config.Config;
import psychic.systems.config.ConfigManager;
import psychic.systems.friends.Friends;
import psychic.systems.hud.Hud;
import psychic.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class Systems {
    @SuppressWarnings("rawtypes")
    private static final Map<Class<? extends System>, System<?>> systems = new Reference2ReferenceOpenHashMap<>();
    private static final List<Runnable> preLoadTasks = new ArrayList<>(1);

    public static void addPreLoadTask(Runnable task) {
        preLoadTasks.add(task);
    }

    public static void init() {
        // Has to be registered first so the hidden modules list in config tab can resolve modules
        add(new Modules());

        Config config = new Config();
        add(config);

        // Registers the colors from config tab. This allows rainbow colours to work for friends.
        config.settings.registerColorSettings(null);

        add(new Friends());
        add(new Hud());

        Psychic.EVENT_BUS.subscribe(Systems.class);
    }

    public static System<?> add(System<?> system) {
        systems.put(system.getClass(), system);
        Psychic.EVENT_BUS.subscribe(system);
        system.init();

        return system;
    }

    public static Collection<System<?>> getAll() {
        return systems.values();
    }

    // save/load

    @EventHandler
    private static void onGameJoined(GameJoinedEvent event) {
        ConfigManager.onGameJoined();
    }

    @EventHandler
    private static void onGameLeft(GameLeftEvent event) {
        save();
    }

    public static void save(File folder) {
        long start = java.lang.System.currentTimeMillis();
        Psychic.LOG.info("Saving");

        if (folder != null) {
            ConfigManager.save(new File(folder, ConfigManager.CONFIG_FILE.getName()));
        } else {
            ConfigManager.save();
        }

        Friends friends = Friends.get();
        if (friends != null) friends.save(folder);

        Psychic.LOG.info("Saved in {} milliseconds.", java.lang.System.currentTimeMillis() - start);
    }

    public static void save() {
        save(null);
    }

    public static void load(File folder) {
        long start = java.lang.System.currentTimeMillis();
        Psychic.LOG.info("Loading");

        for (Runnable task : preLoadTasks) task.run();

        if (folder != null) {
            ConfigManager.loadFromFile(new File(folder, ConfigManager.CONFIG_FILE.getName()));
        } else {
            ConfigManager.load();
        }

        Friends friends = Friends.get();
        if (friends != null) friends.load(folder);

        Psychic.LOG.info("Loaded in {} milliseconds", java.lang.System.currentTimeMillis() - start);
    }

    public static void load() {
        load(null);
    }

    @SuppressWarnings("unchecked")
    public static <T extends System<?>> T get(Class<T> klass) {
        return (T) systems.get(klass);
    }
}
