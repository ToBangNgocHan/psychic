/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.config;

import psychic.Psychic;
import psychic.gui.GuiThemes;
import psychic.settings.Setting;
import psychic.systems.System;
import psychic.systems.Systems;
import psychic.systems.friends.Friends;
import psychic.systems.hud.Hud;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.combat.*;
import psychic.systems.modules.misc.ChestStealer;
import psychic.systems.modules.movement.*;
import psychic.systems.modules.movement.speed.Speed;
import psychic.systems.modules.player.AutoClicker;
import psychic.systems.modules.player.InventoryCleaner;
import psychic.systems.modules.player.Reach;
import psychic.utils.files.StreamUtils;
import psychic.utils.misc.NbtUtils;
import psychic.utils.network.Http;
import psychic.utils.network.MeteorExecutor;
import psychic.utils.player.ChatUtils;
import psychic.utils.render.NotificationManager;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static psychic.Psychic.mc;

public final class ConfigManager {
    public static final File CONFIG_FILE = new File(Psychic.FOLDER, "config.json");
    public static final File CONFIGS_FOLDER = new File(Psychic.FOLDER, "configs");

    private static final DateTimeFormatter BACKUP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ROOT);
    private static final Map<String, String> serverBindings = new LinkedHashMap<>();

    private ConfigManager() {
    }

    // Serialization of all non-friend systems + GUI into a single CompoundTag / JSON

    public static CompoundTag toTag() {
        CompoundTag root = new CompoundTag();
        root.putString("format", "psychic-config");
        root.putString("version", Psychic.VERSION.toString());

        for (System<?> system : Systems.getAll()) {
            if (system instanceof Friends) continue;
            if (system.getName() == null) continue;

            CompoundTag tag = system.toTag();
            if (tag != null) root.put(system.getName(), tag);
        }

        CompoundTag guiTag = GuiThemes.toTag();
        if (guiTag != null) root.put("gui", guiTag);

        if (!serverBindings.isEmpty()) {
            CompoundTag bindingsTag = new CompoundTag();
            for (Map.Entry<String, String> entry : serverBindings.entrySet()) {
                bindingsTag.putString(entry.getKey(), entry.getValue());
            }
            root.put("serverBindings", bindingsTag);
        }

        return root;
    }

    public static boolean fromTag(@Nullable CompoundTag root) {
        if (root == null) return false;

        boolean loadedAny = false;

        // Load Config first so global settings (like font/aliases) are ready
        Config config = Config.get();
        if (config != null && root.contains(config.getName())) {
            config.fromTag(root.getCompoundOrEmpty(config.getName()));
            loadedAny = true;
        }

        // Load Modules (resetting module settings first to ensure clean state)
        Modules modules = Modules.get();
        if (modules != null && root.contains(modules.getName())) {
            modules.resetSettings();
            modules.fromTag(root.getCompoundOrEmpty(modules.getName()));
            loadedAny = true;
        }

        // Load remaining non-friend systems (Hud and any future systems)
        for (System<?> system : Systems.getAll()) {
            if (system instanceof Friends || system instanceof Config || system instanceof Modules) continue;
            if (system.getName() == null) continue;

            if (root.contains(system.getName())) {
                system.fromTag(root.getCompoundOrEmpty(system.getName()));
                loadedAny = true;
            }
        }

        // Load GUI theme & window configs
        if (root.contains("gui")) {
            GuiThemes.fromTag(root.getCompoundOrEmpty("gui"));
            loadedAny = true;
        }

        // Merge server auto-config bindings (preserve existing rules when loading external profiles)
        if (root.contains("serverBindings")) {
            CompoundTag bindingsTag = root.getCompoundOrEmpty("serverBindings");
            for (String key : bindingsTag.keySet()) {
                String value = bindingsTag.getStringOr(key, "").trim();
                if (!key.isBlank() && !value.isEmpty()) {
                    serverBindings.put(normalizeHost(key), value);
                }
            }
        }

        return loadedAny;
    }

    public static String toJsonString() {
        return NbtUtils.toJsonString(toTag());
    }

    public static @Nullable String toShareCode() {
        try {
            return ConfigShareCodec.encodeProfile(toTag());
        } catch (IOException e) {
            Psychic.LOG.error("Error encoding config share code", e);
            return null;
        }
    }

    public static boolean copyShareCodeToClipboard() {
        String code = toShareCode();
        if (code == null) return false;
        try {
            mc.keyboardHandler.setClipboard(code);
            return true;
        } catch (Exception e) {
            Psychic.LOG.error("Error copying config share code to clipboard", e);
            return false;
        }
    }

    public static boolean loadFromShareCode(String code) {
        CompoundTag tag = ConfigShareCodec.decodeProfile(code);
        if (tag == null) return false;

        boolean ok = fromTag(tag);
        if (ok) save();
        return ok;
    }

    public static boolean copyModuleShareCode(Module module) {
        try {
            String code = ConfigShareCodec.encodeModule(module);
            mc.keyboardHandler.setClipboard(code);
            return true;
        } catch (Exception e) {
            Psychic.LOG.error("Error copying module share code for '{}'", module.name, e);
            return false;
        }
    }

    public static LoadResult applyModuleShareCode(@Nullable Module expectedModule, String code) {
        ConfigShareCodec.ModuleShareData data = ConfigShareCodec.decodeModule(code);
        if (data == null) {
            return LoadResult.fail("Invalid module share code (expected " + ConfigShareCodec.MODULE_PREFIX + "...).");
        }

        Module target = expectedModule != null ? expectedModule : Modules.get().get(data.moduleName());
        if (target == null) {
            return LoadResult.fail("Unknown module in share code: " + data.moduleName());
        }
        if (expectedModule != null && !expectedModule.name.equals(data.moduleName())) {
            return LoadResult.fail("Share code is for '" + data.moduleName() + "', not '" + expectedModule.name + "'.");
        }

        if (!data.settings().isEmpty()) target.settings.fromTag(data.settings());
        else target.settings.reset();

        save();
        return LoadResult.ok(target.title);
    }

    public static boolean loadFromString(String content) {
        if (content == null || content.isBlank()) return false;
        String trimmed = content.trim();
        if (ConfigShareCodec.isProfileCode(trimmed)) {
            return loadFromShareCode(trimmed);
        }

        CompoundTag tag = NbtUtils.fromJsonString(trimmed);
        if (tag == null) return false;

        boolean ok = fromTag(tag);
        if (ok) save();
        return ok;
    }

    // Save / Load default unified config.json

    public static void save() {
        save(CONFIG_FILE);
    }

    public static boolean save(File file) {
        try {
            if (file.getParentFile() != null) file.getParentFile().mkdirs();

            File tempFile = File.createTempFile(Psychic.MOD_ID, file.getName());
            Files.writeString(tempFile.toPath(), toJsonString(), StandardCharsets.UTF_8);

            try {
                Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException _) {
                StreamUtils.copy(tempFile, file);
            }

            tempFile.delete();
            return true;
        } catch (IOException e) {
            Psychic.LOG.error("Error saving config to '{}'", file, e);
            return false;
        }
    }

    public static void load() {
        load(CONFIG_FILE, true);
    }

    public static boolean loadFromFile(File file) {
        boolean ok = load(file, false);
        if (ok && !file.equals(CONFIG_FILE)) save();
        return ok;
    }

    private static boolean load(File file, boolean allowLegacyMigration) {
        if (file.exists()) {
            try {
                if (file.getName().toLowerCase(Locale.ROOT).endsWith(".nbt")) {
                    CompoundTag tag = NbtIo.read(file.toPath());
                    return fromTag(tag);
                }

                String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                CompoundTag tag = NbtUtils.fromJsonString(content);
                if (tag != null) {
                    return fromTag(tag);
                }

                backupCorrupted(file);
                return false;
            } catch (Exception e) {
                Psychic.LOG.error("Error loading config from '{}'", file, e);
                backupCorrupted(file);
                return false;
            }
        }

        if (allowLegacyMigration && migrateLegacyNbt()) {
            save();
            return true;
        }

        // First run with no config file: initialize default HUD layout
        Hud hud = Hud.get();
        if (hud != null) hud.resetToDefaultElements();
        return false;
    }

    // Named profiles in psychic/configs/<name>.json

    public static File getProfileFile(String name) {
        String clean = sanitizeProfileName(name);
        if (!clean.toLowerCase(Locale.ROOT).endsWith(".json")) clean += ".json";
        return new File(CONFIGS_FOLDER, clean);
    }

    public static boolean saveProfile(String name) {
        String clean = sanitizeProfileName(name);
        if (clean.isEmpty()) return false;
        return save(getProfileFile(clean));
    }

    public static boolean deleteProfile(String name) {
        File file = getProfileFile(name);
        return file.exists() && file.delete();
    }

    public static List<String> listProfiles() {
        if (!CONFIGS_FOLDER.exists() || !CONFIGS_FOLDER.isDirectory()) return Collections.emptyList();

        File[] files = CONFIGS_FOLDER.listFiles((_, name) -> name.toLowerCase(Locale.ROOT).endsWith(".json"));
        if (files == null || files.length == 0) return Collections.emptyList();

        List<String> names = new ArrayList<>(files.length);
        for (File file : files) {
            String n = file.getName();
            names.add(n.substring(0, n.length() - 5));
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    // LiquidBounce-style Server AutoConfig bindings

    public static void bindServer(String serverPattern, String source) {
        String key = normalizeHost(serverPattern);
        if (key.isEmpty() || source == null || source.isBlank()) return;
        serverBindings.put(key, source.trim());
        save();
    }

    public static boolean unbindServer(String serverPattern) {
        String key = normalizeHost(serverPattern);
        if (serverBindings.remove(key) != null) {
            save();
            return true;
        }
        return false;
    }

    public static Map<String, String> getServerBindings() {
        return Collections.unmodifiableMap(serverBindings);
    }

    public static @Nullable String getCurrentServerAddress() {
        if (mc == null) return null;
        ServerData data = mc.getCurrentServer();
        if (data == null || data.ip == null || data.ip.isBlank()) return null;
        return normalizeHost(data.ip);
    }

    public static @Nullable String findBoundConfig(String host) {
        String normalized = normalizeHost(host);
        if (normalized.isEmpty()) return null;

        // Exact match first
        String exact = serverBindings.get(normalized);
        if (exact != null) return exact;

        // Wildcard match (*.example.com)
        for (Map.Entry<String, String> entry : serverBindings.entrySet()) {
            String pattern = entry.getKey();
            if (pattern.startsWith("*.")) {
                String suffix = pattern.substring(1); // ".example.com"
                String bare = pattern.substring(2);   // "example.com"
                if (normalized.equals(bare) || normalized.endsWith(suffix)) {
                    return entry.getValue();
                }
            }
        }

        return null;
    }

    public static void onGameJoined() {
        String host = getCurrentServerAddress();
        if (host == null) return;

        String bound = findBoundConfig(host);
        if (bound == null) return;

        loadFromSource(bound, result -> {
            if (result.success()) {
                NotificationManager.post("AutoConfig", "Loaded " + result.message() + " for " + host, NotificationManager.Type.INFO, 3500L);
                ChatUtils.infoPrefix("AutoConfig", "Loaded (highlight)%s(default) for (highlight)%s(default).", result.message(), host);
            } else {
                NotificationManager.post("AutoConfig", "Failed for " + host, NotificationManager.Type.WARNING, 3500L);
                ChatUtils.errorPrefix("AutoConfig", "Failed to auto-load '%s' for %s: %s", bound, host, result.message());
            }
        });
    }

    private static String normalizeHost(String address) {
        String s = address.trim().toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        if (colon > 0 && !s.startsWith("http://") && !s.startsWith("https://")) {
            s = s.substring(0, colon);
        }
        return s;
    }

    // One-click Closet / Legit tuning preset across all core modules

    public static void applyLegitPreset() {
        Config cfg = Config.get();
        if (cfg != null) {
            cfg.rotationHoldTicks.set(3);
            cfg.rotationGcdFix.set(true);
            cfg.rotationSmoothMode.set(Config.RotationSmoothMode.Sigmoid);
            cfg.rotationTurnSpeed.set(38.0);
            cfg.rotationSmoothReturn.set(true);
            cfg.rotationNoise.set(0.2);
            cfg.movementCorrection.set(Config.MovementCorrectionMode.Silent);
        }

        tune(KillAura.class,
            "range", "3.05",
            "walls-range", "0.0",
            "fov", "115.0",
            "raycast", "true",
            "smart-aim", "true",
            "aim-jitter", "0.45",
            "hit-select", "Reduce",
            "fail-swing", "true",
            "fail-swing-range", "4.6",
            "only-on-click", "true",
            "pause-in-screens", "true",
            "pause-on-use", "true",
            "delay-jitter", "2",
            "hit-chance", "92"
        );

        tune(TriggerBot.class,
            "range", "3.0",
            "only-while-clicking", "true",
            "pause-in-screens", "true",
            "pause-on-use", "true",
            "reaction-delay-ms", "75",
            "hit-chance", "92",
            "min-random-delay", "1",
            "max-random-delay", "3",
            "smart-crit", "true"
        );

        tune(AimAssist.class,
            "range", "4.5",
            "fov", "75.0",
            "only-while-clicking", "true",
            "pause-when-breaking", "true",
            "weapon-only", "true",
            "smart-aim", "true",
            "smooth-curve", "Sigmoid",
            "horizontal-speed", "4.5",
            "vertical-speed", "2.8",
            "gcd-fix", "true"
        );

        tune(Velocity.class,
            "knockback-mode", "JumpReset",
            "chance", "85",
            "pause-on-flag", "true",
            "pause-in-liquids", "true",
            "pause-on-fire", "true"
        );

        tune(Backtrack.class,
            "delay", "90",
            "min-range", "1.6",
            "max-range", "4.2",
            "smart-flush", "true",
            "flush-on-hurt", "true"
        );

        tune(FakeLag.class,
            "mode", "Dynamic",
            "delay", "150",
            "min-range", "2.2",
            "max-range", "5.5",
            "flush-on-attack", "true",
            "flush-on-action", "true",
            "flush-on-hurt", "true"
        );

        tune(Reach.class,
            "extra-block-reach", "0.0",
            "min-entity-reach", "0.04",
            "extra-entity-reach", "0.16",
            "chance", "80",
            "disable-in-water", "true"
        );

        tune(Hitboxes.class,
            "expand", "0.08",
            "ignore-friends", "true",
            "ignore-bots", "true",
            "only-on-weapon", "true"
        );

        tune(AutoTotem.class,
            "instant-refill", "false",
            "refill-delay-ms", "110",
            "hotbar-first", "true",
            "only-when-still", "true"
        );

        tune(Scaffold.class,
            "rotate", "true",
            "air-place", "false",
            "eagle", "true",
            "eagle-edge-distance", "0.25",
            "sprint-mode", "Deny"
        );

        tune(AutoClicker.class,
            "click-pattern", "Gaussian",
            "only-while-holding", "true",
            "min-cps-left", "8",
            "max-cps-left", "12",
            "pause-on-block", "true"
        );

        tune(ChestStealer.class,
            "check-title", "true",
            "start-delay-ms", "160",
            "delay-ms", "110",
            "random-delay", "true",
            "selection-mode", "Nearest",
            "close-delay-ms", "120"
        );

        tune(InventoryCleaner.class,
            "only-in-inventory", "true",
            "stop-while-moving", "true",
            "delay-ms", "130",
            "random-delay", "true"
        );

        tune(Speed.class,
            "mode", "LegitHop",
            "legit-fast-fall", "true",
            "timer", "1.0"
        );

        tune(NoFall.class,
            "mode", "Blink"
        );

        save();
        NotificationManager.post("Legit Preset", "Applied closet/legit settings across core modules", NotificationManager.Type.INFO, 3500L);
    }

    private static void tune(Class<? extends Module> klass, String... kvPairs) {
        Module module = Modules.get().get(klass);
        if (module == null) return;
        for (int i = 0; i + 1 < kvPairs.length; i += 2) {
            Setting<?> setting = module.settings.get(kvPairs[i]);
            if (setting != null) setting.parse(kvPairs[i + 1]);
        }
    }

    // Multi-source loader: URL, file path, named profile, or clipboard

    public static void loadFromSource(String source, Consumer<LoadResult> callback) {
        String trimmed = source.trim();
        if (trimmed.isEmpty()) {
            callback.accept(LoadResult.fail("Config source cannot be empty."));
            return;
        }

        // 1. Direct compact share code (PSYCHIC1:... or PSYCHICM1:...)
        if (ConfigShareCodec.isProfileCode(trimmed)) {
            boolean ok = loadFromShareCode(trimmed);
            callback.accept(ok
                ? LoadResult.ok("share code")
                : LoadResult.fail("Invalid or corrupted Psychic config share code."));
            return;
        }
        if (ConfigShareCodec.isModuleCode(trimmed)) {
            callback.accept(applyModuleShareCode(null, trimmed));
            return;
        }

        // 2. Clipboard keyword
        if (trimmed.equalsIgnoreCase("clipboard")) {
            String clip = mc.keyboardHandler.getClipboard();
            if (clip != null && ConfigShareCodec.isModuleCode(clip.trim())) {
                callback.accept(applyModuleShareCode(null, clip.trim()));
                return;
            }
            boolean ok = loadFromClipboard();
            callback.accept(ok
                ? LoadResult.ok("clipboard")
                : LoadResult.fail("Clipboard does not contain valid Psychic config JSON or share code."));
            return;
        }

        // 3. Remote URL (http:// or https://)
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            loadFromUrl(trimmed, callback);
            return;
        }

        // 3. Local file path or named profile
        File resolved = resolveLocalFile(trimmed);
        if (resolved == null || !resolved.exists() || !resolved.isFile()) {
            callback.accept(LoadResult.fail("Config file not found: " + trimmed));
            return;
        }

        boolean ok = loadFromFile(resolved);
        callback.accept(ok
            ? LoadResult.ok(resolved.getName())
            : LoadResult.fail("Failed to parse config file: " + resolved.getName()));
    }

    public static void loadFromUrl(String url, Consumer<LoadResult> callback) {
        MeteorExecutor.execute(() -> {
            String body = Http.get(url)
                .exceptionHandler(e -> Psychic.LOG.error("Error fetching config from '{}'", url, e))
                .sendString();

            if (body == null || body.isBlank()) {
                mc.execute(() -> callback.accept(LoadResult.fail("Failed to download config from URL.")));
                return;
            }

            CompoundTag tag = NbtUtils.fromJsonString(body);
            if (tag == null) {
                mc.execute(() -> callback.accept(LoadResult.fail("Downloaded content is not valid JSON config.")));
                return;
            }

            mc.execute(() -> {
                boolean ok = fromTag(tag);
                if (ok) save();
                callback.accept(ok
                    ? LoadResult.ok(url)
                    : LoadResult.fail("URL JSON did not contain any valid Psychic config sections."));
            });
        });
    }

    public static boolean copyToClipboard() {
        try {
            mc.keyboardHandler.setClipboard(toJsonString());
            return true;
        } catch (Exception e) {
            Psychic.LOG.error("Error copying config JSON to clipboard", e);
            return false;
        }
    }

    public static boolean loadFromClipboard() {
        String content = mc.keyboardHandler.getClipboard();
        if (content == null || content.isBlank()) return false;
        return loadFromString(content.trim());
    }

    public static @Nullable File resolveLocalFile(String input) {
        String path = input;
        if (path.startsWith("~/")) {
            path = java.lang.System.getProperty("user.home") + path.substring(1);
        }

        File direct = new File(path);
        if (direct.exists() && direct.isFile()) return direct;

        File profile = getProfileFile(input);
        if (profile.exists() && profile.isFile()) return profile;

        File inRoot = new File(Psychic.FOLDER, input.toLowerCase(Locale.ROOT).endsWith(".json") ? input : input + ".json");
        if (inRoot.exists() && inRoot.isFile()) return inRoot;

        return null;
    }

    private static String sanitizeProfileName(String name) {
        return name.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static void backupCorrupted(File file) {
        if (!file.exists()) return;
        String baseName = file.getName();
        int dot = baseName.lastIndexOf('.');
        String prefix = dot > 0 ? baseName.substring(0, dot) : baseName;
        String ext = dot > 0 ? baseName.substring(dot) : ".json";

        File backup = new File(file.getParentFile(), prefix + "-" + ZonedDateTime.now().format(BACKUP_FORMATTER) + ".backup" + ext);
        try {
            Files.move(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Psychic.LOG.info("Backed up corrupted config to '{}'.", backup);
        } catch (IOException _) {
            StreamUtils.copy(file, backup);
        }
    }

    private static boolean migrateLegacyNbt() {
        boolean migrated = false;

        for (System<?> system : Systems.getAll()) {
            if (system instanceof Friends || system.getName() == null) continue;

            File legacy = new File(Psychic.FOLDER, system.getName() + ".nbt");
            if (legacy.exists()) {
                try {
                    CompoundTag tag = NbtIo.read(legacy.toPath());
                    if (tag != null) {
                        if (system instanceof Modules modules) modules.resetSettings();
                        system.fromTag(tag);
                        migrated = true;
                    }
                } catch (Exception e) {
                    Psychic.LOG.error("Error migrating legacy '{}'", legacy.getName(), e);
                }
            }
        }

        if (GuiThemes.migrateLegacyNbt()) migrated = true;

        if (migrated) {
            Psychic.LOG.info("Migrated legacy NBT configs into unified config.json.");
        }

        return migrated;
    }

    public record LoadResult(boolean success, String message) {
        public static LoadResult ok(String source) {
            return new LoadResult(true, source);
        }

        public static LoadResult fail(String error) {
            return new LoadResult(false, error);
        }
    }
}
