/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.friends;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.util.UndashedUuid;
import psychic.Psychic;
import psychic.systems.System;
import psychic.systems.Systems;
import psychic.utils.files.StreamUtils;
import psychic.utils.misc.NbtUtils;
import psychic.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public class Friends extends System<Friends> implements Iterable<Friend> {
    public static final File FILE = new File(Psychic.FOLDER, "friends.json");

    private final List<Friend> friends = new ArrayList<>();

    public Friends() {
        super("friends");
    }

    public static Friends get() {
        return Systems.get(Friends.class);
    }

    @Override
    public File getFile() {
        return FILE;
    }

    public boolean add(Friend friend) {
        if (friend.name.isEmpty() || friend.name.contains(" ")) return false;
        if (get(friend.name) != null) return false;

        friends.add(friend);
        save();

        return true;
    }

    public boolean remove(Friend friend) {
        if (friends.remove(friend)) {
            save();
            return true;
        }

        return false;
    }

    public Friend get(String name) {
        for (Friend friend : friends) {
            if (friend.name.equalsIgnoreCase(name)) {
                return friend;
            }
        }

        return null;
    }

    public Friend get(Player player) {
        return get(player.getName().getString());
    }

    public Friend get(PlayerInfo player) {
        return get(player.getProfile().name());
    }

    public boolean isFriend(Player player) {
        return player != null && get(player) != null;
    }

    public boolean isFriend(PlayerInfo player) {
        return get(player) != null;
    }

    public boolean shouldAttack(Player player) {
        return !isFriend(player);
    }

    public int count() {
        return friends.size();
    }

    public boolean isEmpty() {
        return friends.isEmpty();
    }

    @Override
    public @NonNull Iterator<Friend> iterator() {
        return friends.iterator();
    }

    // JSON persistence (standalone friends.json)

    @Override
    public void save(File folder) {
        File file = folder != null ? new File(folder, FILE.getName()) : FILE;

        try {
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            File tempFile = File.createTempFile(Psychic.MOD_ID, file.getName());
            Files.writeString(tempFile.toPath(), NbtUtils.GSON.toJson(toJson()), StandardCharsets.UTF_8);

            try {
                Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException _) {
                StreamUtils.copy(tempFile, file);
            }

            tempFile.delete();
        } catch (IOException e) {
            Psychic.LOG.error("Error saving friends.json", e);
        }
    }

    @Override
    public void load(File folder) {
        File file = folder != null ? new File(folder, FILE.getName()) : FILE;

        if (file.exists()) {
            try {
                String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                fromJson(JsonParser.parseString(content));
                return;
            } catch (Exception e) {
                Psychic.LOG.error("Error loading friends.json", e);
                return;
            }
        }

        // One-time migration from legacy friends.nbt
        File legacyFile = new File(folder != null ? folder : Psychic.FOLDER, "friends.nbt");
        if (legacyFile.exists()) {
            try {
                CompoundTag tag = NbtIo.read(legacyFile.toPath());
                if (tag != null) {
                    fromTag(tag);
                    save(folder);
                }
            } catch (IOException e) {
                Psychic.LOG.error("Error migrating legacy friends.nbt", e);
            }
        }
    }

    public JsonArray toJson() {
        JsonArray arr = new JsonArray();
        for (Friend friend : friends) {
            JsonObject obj = new JsonObject();
            obj.addProperty("name", friend.name);
            UUID id = friend.getId();
            if (id != null) obj.addProperty("id", UndashedUuid.toString(id));
            arr.add(obj);
        }
        return arr;
    }

    public void fromJson(JsonElement root) {
        friends.clear();

        JsonArray arr = null;
        if (root != null && root.isJsonArray()) {
            arr = root.getAsJsonArray();
        } else if (root != null && root.isJsonObject() && root.getAsJsonObject().has("friends")) {
            JsonElement el = root.getAsJsonObject().get("friends");
            if (el.isJsonArray()) arr = el.getAsJsonArray();
        }

        if (arr != null) {
            for (JsonElement element : arr) {
                if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                    String name = element.getAsString().trim();
                    if (!name.isEmpty() && get(name) == null) friends.add(new Friend(name));
                } else if (element.isJsonObject()) {
                    JsonObject obj = element.getAsJsonObject();
                    if (!obj.has("name")) continue;

                    String name = obj.get("name").getAsString().trim();
                    if (name.isEmpty() || get(name) != null) continue;

                    String uuid = obj.has("id") && !obj.get("id").isJsonNull() ? obj.get("id").getAsString() : "";
                    Friend friend = !uuid.isBlank()
                        ? new Friend(name, UndashedUuid.fromStringLenient(uuid))
                        : new Friend(name);

                    friends.add(friend);
                }
            }
        }

        Collections.sort(friends);
        MeteorExecutor.execute(() -> friends.forEach(Friend::updateInfo));
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();

        tag.put("friends", NbtUtils.listToTag(friends));

        return tag;
    }

    @Override
    public Friends fromTag(CompoundTag tag) {
        friends.clear();

        for (Tag itemTag : tag.getListOrEmpty("friends")) {
            CompoundTag friendTag = (CompoundTag) itemTag;
            if (!friendTag.contains("name")) continue;

            String name = friendTag.getStringOr("name", "");
            if (get(name) != null) continue;

            String uuid = friendTag.getStringOr("id", "");
            Friend friend = !uuid.isBlank()
                ? new Friend(name, UndashedUuid.fromStringLenient(uuid))
                : new Friend(name);

            friends.add(friend);
        }

        Collections.sort(friends);

        MeteorExecutor.execute(() -> friends.forEach(Friend::updateInfo));

        return this;
    }
}
