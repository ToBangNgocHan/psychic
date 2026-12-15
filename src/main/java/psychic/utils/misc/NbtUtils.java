/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.utils.misc;

import com.google.gson.*;
import it.unimi.dsi.fastutil.io.FastByteArrayInputStream;
import it.unimi.dsi.fastutil.io.FastByteArrayOutputStream;
import psychic.Psychic;
import net.minecraft.nbt.*;

import java.util.*;
import org.jspecify.annotations.Nullable;

import static psychic.Psychic.mc;

public class NbtUtils {
    public static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create();

    public static <T extends ISerializable<?>> ListTag listToTag(Iterable<T> list) {
        ListTag tag = new ListTag();
        for (T item : list) tag.add(item.toTag());
        return tag;
    }

    public static <T> List<T> listFromTag(ListTag tag, ToValue<T> toItem) {
        List<T> list = new ArrayList<>(tag.size());
        for (Tag itemTag : tag) {
            T value = toItem.toValue(itemTag);
            if (value != null) list.add(value);
        }
        return list;
    }

    public static <K, V extends ISerializable<?>> CompoundTag mapToTag(Map<K, V> map) {
        CompoundTag tag = new CompoundTag();
        for (var entry : map.entrySet()) tag.put(entry.getKey().toString(), entry.getValue().toTag());
        return tag;
    }

    public static <K, V> Map<K, V> mapFromTag(CompoundTag tag, ToKey<K> toKey, ToValue<V> toValue) {
        Map<K, V> map = HashMap.newHashMap(tag.size());
        for (String key : tag.keySet()) map.put(toKey.toKey(key), toValue.toValue(tag.get(key)));
        return map;
    }

    public static boolean toClipboard(ISerializable<?> serializable) {
        return toClipboard(serializable.toTag());
    }

    public static boolean toClipboard(CompoundTag tag) {
        String preClipboard = mc.keyboardHandler.getClipboard();
        try {
            var byteArrayOutputStream = new FastByteArrayOutputStream();
            NbtIo.writeCompressed(tag, byteArrayOutputStream);
            mc.keyboardHandler.setClipboard(Base64.getEncoder().encodeToString(byteArrayOutputStream.toByteArray()));
            return true;
        } catch (Exception e) {
            Psychic.LOG.error("Error copying NBT to clipboard!", e);
            mc.keyboardHandler.setClipboard(preClipboard);
            return false;
        }
    }

    public static boolean fromClipboard(ISerializable<?> serializable) {
        CompoundTag tag = fromClipboard();
        if (tag == null) return false;

        CompoundTag sourceTag = serializable.toTag();
        for (String key : sourceTag.keySet()) {
            if (!tag.contains(key)) return false;
        }

        serializable.fromTag(tag);
        return true;
    }

    public static @Nullable CompoundTag fromClipboard() {
        String content = mc.keyboardHandler.getClipboard().trim();
        if (content.startsWith("{")) {
            return fromJsonString(content);
        }

        try {
            byte[] data = Base64.getDecoder().decode(content);
            var bis = new FastByteArrayInputStream(data);
            return NbtIo.readCompressed(bis, NbtAccounter.unlimitedHeap());
        } catch (Exception e) {
            Psychic.LOG.error("Invalid NBT data pasted!", e);
            return null;
        }
    }

    // JSON <-> NBT conversion

    public static JsonObject toJson(CompoundTag tag) {
        JsonObject obj = new JsonObject();
        for (String key : tag.keySet()) {
            Tag value = tag.get(key);
            if (value != null) obj.add(key, toJson(value));
        }
        return obj;
    }

    public static JsonElement toJson(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            return toJson(compound);
        } else if (tag instanceof ByteTag byteTag) {
            return new JsonPrimitive(byteTag.byteValue() != 0);
        } else if (tag instanceof ShortTag shortTag) {
            return new JsonPrimitive(shortTag.shortValue());
        } else if (tag instanceof IntTag intTag) {
            return new JsonPrimitive(intTag.intValue());
        } else if (tag instanceof LongTag longTag) {
            return new JsonPrimitive(longTag.longValue());
        } else if (tag instanceof FloatTag floatTag) {
            return new JsonPrimitive(floatTag.floatValue());
        } else if (tag instanceof DoubleTag doubleTag) {
            return new JsonPrimitive(doubleTag.doubleValue());
        } else if (tag instanceof StringTag stringTag) {
            return new JsonPrimitive(stringTag.value());
        } else if (tag instanceof IntArrayTag intArray) {
            JsonArray arr = new JsonArray();
            for (int v : intArray.getAsIntArray()) arr.add(v);
            return arr;
        } else if (tag instanceof ByteArrayTag byteArray) {
            JsonArray arr = new JsonArray();
            for (byte v : byteArray.getAsByteArray()) arr.add(v);
            return arr;
        } else if (tag instanceof LongArrayTag longArray) {
            JsonArray arr = new JsonArray();
            for (long v : longArray.getAsLongArray()) arr.add(v);
            return arr;
        } else if (tag instanceof ListTag listTag) {
            JsonArray arr = new JsonArray();
            for (Tag element : listTag) arr.add(toJson(element));
            return arr;
        }

        return JsonNull.INSTANCE;
    }

    public static CompoundTag fromJson(JsonObject object) {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            Tag converted = fromJson(entry.getValue());
            if (converted != null) tag.put(entry.getKey(), converted);
        }
        return tag;
    }

    public static @Nullable Tag fromJson(JsonElement element) {
        if (element == null || element.isJsonNull()) return null;

        if (element.isJsonObject()) {
            return fromJson(element.getAsJsonObject());
        } else if (element.isJsonPrimitive()) {
            JsonPrimitive prim = element.getAsJsonPrimitive();
            if (prim.isBoolean()) {
                return ByteTag.valueOf(prim.getAsBoolean());
            } else if (prim.isString()) {
                return StringTag.valueOf(prim.getAsString());
            } else if (prim.isNumber()) {
                String raw = prim.getAsString();
                if (!raw.contains(".") && !raw.contains("e") && !raw.contains("E")) {
                    try {
                        return IntTag.valueOf(Integer.parseInt(raw));
                    } catch (NumberFormatException _) {
                        try {
                            return LongTag.valueOf(Long.parseLong(raw));
                        } catch (NumberFormatException _) {
                            // Fall through to double
                        }
                    }
                }
                return DoubleTag.valueOf(prim.getAsDouble());
            }
        } else if (element.isJsonArray()) {
            JsonArray arr = element.getAsJsonArray();
            if (!arr.isEmpty() && isAllInts(arr)) {
                int[] ints = new int[arr.size()];
                for (int i = 0; i < arr.size(); i++) {
                    ints[i] = arr.get(i).getAsInt();
                }
                return new IntArrayTag(ints);
            }

            ListTag list = new ListTag();
            for (JsonElement item : arr) {
                Tag converted = fromJson(item);
                if (converted != null) list.add(converted);
            }
            return list;
        }

        return null;
    }

    private static boolean isAllInts(JsonArray arr) {
        for (JsonElement item : arr) {
            if (!item.isJsonPrimitive()) return false;
            JsonPrimitive prim = item.getAsJsonPrimitive();
            if (!prim.isNumber()) return false;
            String raw = prim.getAsString();
            if (raw.contains(".") || raw.contains("e") || raw.contains("E")) return false;
            try {
                Integer.parseInt(raw);
            } catch (NumberFormatException _) {
                return false;
            }
        }
        return true;
    }

    public static String toJsonString(CompoundTag tag) {
        return GSON.toJson(toJson(tag));
    }

    public static @Nullable CompoundTag fromJsonString(String json) {
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (parsed.isJsonObject()) return fromJson(parsed.getAsJsonObject());
        } catch (Exception e) {
            Psychic.LOG.error("Invalid JSON config data!", e);
        }
        return null;
    }

    public interface ToKey<T> {
        T toKey(String string);
    }

    public interface ToValue<T> {
        T toValue(Tag tag);
    }
}
