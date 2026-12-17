/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's ProfileCodes / ModuleCodes (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import org.jspecify.annotations.Nullable;
import psychic.systems.modules.Module;
import psychic.utils.misc.NbtUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compact, clipboard- and chat-friendly share code codec for full Psychic configs
 * ({@code PSYCHIC1:...}) and single module configs ({@code PSYCHICM1:...}).
 * Uses compact JSON + GZIP + URL-safe Base64 with a hard decompression size cap.
 */
public final class ConfigShareCodec {
    public static final String PROFILE_PREFIX = "PSYCHIC1:";
    public static final String MODULE_PREFIX = "PSYCHICM1:";
    public static final int MAX_DECOMPRESSED_BYTES = 1_048_576; // 1 MiB safety limit

    private static final Gson COMPACT_GSON = new GsonBuilder()
        .disableHtmlEscaping()
        .create();

    private ConfigShareCodec() {
    }

    public static boolean isProfileCode(@Nullable String input) {
        return input != null && input.trim().startsWith(PROFILE_PREFIX);
    }

    public static boolean isModuleCode(@Nullable String input) {
        return input != null && input.trim().startsWith(MODULE_PREFIX);
    }

    public static String encodeProfile(CompoundTag tag) throws IOException {
        JsonObject json = NbtUtils.toJson(tag);
        return encode(PROFILE_PREFIX, json);
    }

    public static @Nullable CompoundTag decodeProfile(String code) {
        JsonObject json = decode(PROFILE_PREFIX, code);
        return json == null ? null : NbtUtils.fromJson(json);
    }

    public static String encodeModule(Module module) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", module.name);

        CompoundTag settingsTag = module.settings.toTag();
        if (!settingsTag.isEmpty()) tag.put("settings", settingsTag);

        return encode(MODULE_PREFIX, NbtUtils.toJson(tag));
    }

    public static @Nullable ModuleShareData decodeModule(String code) {
        JsonObject json = decode(MODULE_PREFIX, code);
        if (json == null) return null;

        CompoundTag tag = NbtUtils.fromJson(json);
        String name = tag.getStringOr("name", "").trim();
        if (name.isEmpty()) return null;

        CompoundTag settings = tag.contains("settings") ? tag.getCompoundOrEmpty("settings") : new CompoundTag();
        return new ModuleShareData(name, settings);
    }

    private static String encode(String prefix, JsonObject json) throws IOException {
        byte[] raw = COMPACT_GSON.toJson(json).getBytes(StandardCharsets.UTF_8);
        if (raw.length > MAX_DECOMPRESSED_BYTES) {
            throw new IOException("Config payload exceeds maximum share size (" + MAX_DECOMPRESSED_BYTES + " bytes).");
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.min(raw.length, 4096));
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(raw);
        }

        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray());
    }

    private static @Nullable JsonObject decode(String expectedPrefix, @Nullable String input) {
        if (input == null) return null;
        String trimmed = input.trim();
        if (!trimmed.startsWith(expectedPrefix)) return null;

        String payload = trimmed.substring(expectedPrefix.length()).replaceAll("\\s+", "");
        if (payload.isEmpty()) return null;

        try {
            byte[] compressed = Base64.getUrlDecoder().decode(payload);
            byte[] decompressed = gunzipBounded(compressed, MAX_DECOMPRESSED_BYTES);
            if (decompressed == null) return null;

            String jsonText = new String(decompressed, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(jsonText);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception _) {
            return null;
        }
    }

    private static byte @Nullable [] gunzipBounded(byte[] compressed, int maxBytes) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int read;
            while ((read = gzip.read(buf)) != -1) {
                total += read;
                if (total > maxBytes) return null;
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        }
    }

    public record ModuleShareData(String moduleName, CompoundTag settings) {
    }
}
