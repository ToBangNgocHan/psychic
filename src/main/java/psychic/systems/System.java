/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems;

import psychic.systems.config.ConfigManager;
import psychic.utils.misc.ISerializable;
import net.minecraft.nbt.CompoundTag;

import java.io.File;

public abstract class System<T> implements ISerializable<T> {
    private final String name;
    protected boolean isFirstInit;

    public System(String name) {
        this.name = name;
        this.isFirstInit = !ConfigManager.CONFIG_FILE.exists();
    }

    public void init() {
    }

    public void save(File folder) {
        if (folder != null) ConfigManager.save(new File(folder, ConfigManager.CONFIG_FILE.getName()));
        else ConfigManager.save();
    }

    public void save() {
        save(null);
    }

    public void load(File folder) {
        if (folder != null) ConfigManager.loadFromFile(new File(folder, ConfigManager.CONFIG_FILE.getName()));
        else ConfigManager.load();
    }

    public void load() {
        load(null);
    }

    public File getFile() {
        return ConfigManager.CONFIG_FILE;
    }

    public String getName() {
        return name;
    }

    @Override
    public CompoundTag toTag() {
        return null;
    }

    @Override
    public T fromTag(CompoundTag tag) {
        return null;
    }
}
