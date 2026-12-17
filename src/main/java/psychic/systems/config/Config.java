/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.config;

import psychic.Psychic;
import psychic.renderer.Fonts;
import psychic.renderer.text.FontFace;
import psychic.settings.*;
import psychic.systems.System;
import psychic.systems.Systems;
import psychic.systems.modules.Module;
import psychic.utils.render.color.SettingColor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

import static psychic.Psychic.mc;

public class Config extends System<Config> {
    public final Settings settings = new Settings();

    private final SettingGroup sgVisual = settings.createGroup("Visual");
    private final SettingGroup sgModules = settings.createGroup("Modules");
    private final SettingGroup sgRotations = settings.createGroup("Rotations");
    private final SettingGroup sgChat = settings.createGroup("Chat");
    private final SettingGroup sgMisc = settings.createGroup("Misc");

    // Visual

    public final Setting<Boolean> customFont = sgVisual.add(new BoolSetting.Builder()
        .name("custom-font")
        .description("Use a custom font.")
        .defaultValue(true)
        .build()
    );

    public final Setting<FontFace> font = sgVisual.add(new FontFaceSetting.Builder()
        .name("font")
        .description("Custom font to use.")
        .visible(customFont::get)
        .onChanged(Fonts::load)
        .build()
    );

    public final Setting<Double> rainbowSpeed = sgVisual.add(new DoubleSetting.Builder()
        .name("rainbow-speed")
        .description("The global rainbow speed.")
        .defaultValue(0.5)
        .range(0, 10)
        .sliderMax(5)
        .build()
    );

    public final Setting<Boolean> titleScreenCredits = sgVisual.add(new BoolSetting.Builder()
        .name("title-screen-credits")
        .description("Show Psychic credits on title screen")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> titleScreenSplashes = sgVisual.add(new BoolSetting.Builder()
        .name("title-screen-splashes")
        .description("Show Psychic splash texts on title screen")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> customWindowTitle = sgVisual.add(new BoolSetting.Builder()
        .name("custom-window-title")
        .description("Show custom text in the window title.")
        .defaultValue(false)
        .onModuleActivated(_ -> mc.updateTitle())
        .onChanged(_ -> mc.updateTitle())
        .build()
    );

    public final Setting<String> customWindowTitleText = sgVisual.add(new StringSetting.Builder()
        .name("window-title-text")
        .description("The text it displays in the window title.")
        .visible(customWindowTitle::get)
        .defaultValue("Minecraft {mc_version} - {meteor.name} {meteor.version}")
        .onChanged(_ -> mc.updateTitle())
        .build()
    );

    public final Setting<SettingColor> friendColor = sgVisual.add(new ColorSetting.Builder()
        .name("friend-color")
        .description("The color used to show friends.")
        .defaultValue(new SettingColor(0, 255, 180))
        .build()
    );

    public final Setting<Boolean> syncListSettingWidths = sgVisual.add(new BoolSetting.Builder()
        .name("sync-list-setting-widths")
        .description("Prevents the list setting screens from moving around as you add & remove elements.")
        .defaultValue(false)
        .build()
    );

    // Modules

    public final Setting<List<Module>> hiddenModules = sgModules.add(new ModuleListSetting.Builder()
        .name("hidden-modules")
        .description("Prevent these modules from being rendered as options in the clickgui.")
        .build()
    );

    public final Setting<Integer> moduleSearchCount = sgModules.add(new IntSetting.Builder()
        .name("module-search-count")
        .description("Amount of modules and settings to be shown in the module search bar.")
        .defaultValue(8)
        .min(1).sliderMax(12)
        .build()
    );

    public final Setting<Boolean> moduleAliases = sgModules.add(new BoolSetting.Builder()
        .name("search-module-aliases")
        .description("Whether or not module aliases will be used in the module search bar.")
        .defaultValue(true)
        .build()
    );

    // Chat

    public final Setting<String> prefix = sgChat.add(new StringSetting.Builder()
        .name("prefix")
        .description("Prefix.")
        .defaultValue(".")
        .build()
    );

    public final Setting<Boolean> chatFeedback = sgChat.add(new BoolSetting.Builder()
        .name("chat-feedback")
        .description("Sends chat feedback when meteor performs certain actions.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> deleteChatFeedback = sgChat.add(new BoolSetting.Builder()
        .name("delete-chat-feedback")
        .description("Delete previous matching chat feedback to keep chat clear.")
        .visible(chatFeedback::get)
        .defaultValue(true)
        .build()
    );

    // Rotations (LiquidBounce-style)

    public final Setting<Integer> rotationHoldTicks = sgRotations.add(new IntSetting.Builder()
        .name("rotation-hold")
        .description("How long to hold server side rotation when not sending any packets.")
        .defaultValue(4)
        .min(0)
        .sliderMax(20)
        .build()
    );

    public final Setting<Boolean> rotationGcdFix = sgRotations.add(new BoolSetting.Builder()
        .name("gcd-fix")
        .description("Quantizes server rotations to exact Minecraft mouse sensitivity steps (anti-cheat GCD bypass).")
        .defaultValue(true)
        .build()
    );

    public final Setting<RotationSmoothMode> rotationSmoothMode = sgRotations.add(new EnumSetting.Builder<RotationSmoothMode>()
        .name("smooth-mode")
        .description("How server rotations transition toward targets.")
        .defaultValue(RotationSmoothMode.Sigmoid)
        .build()
    );

    public final Setting<Double> rotationTurnSpeed = sgRotations.add(new DoubleSetting.Builder()
        .name("turn-speed")
        .description("Maximum rotation turn speed in degrees per tick when smoothing is enabled.")
        .defaultValue(48.0)
        .range(5.0, 180.0)
        .sliderRange(10.0, 120.0)
        .visible(() -> rotationSmoothMode.get() != RotationSmoothMode.Instant)
        .build()
    );

    public final Setting<Boolean> rotationSmoothReturn = sgRotations.add(new BoolSetting.Builder()
        .name("smooth-return")
        .description("Smoothly rotates server view back to your camera instead of snapping in 1 tick.")
        .defaultValue(true)
        .visible(() -> rotationSmoothMode.get() != RotationSmoothMode.Instant)
        .build()
    );

    public final Setting<Double> rotationNoise = sgRotations.add(new DoubleSetting.Builder()
        .name("micro-noise")
        .description("Subtle organic hand-tremor noise (degrees) applied before GCD quantization.")
        .defaultValue(0.15)
        .range(0.0, 1.5)
        .sliderRange(0.0, 1.0)
        .build()
    );

    public final Setting<MovementCorrectionMode> movementCorrection = sgRotations.add(new EnumSetting.Builder<MovementCorrectionMode>()
        .name("movement-correction")
        .description("Corrects movement direction to align with server-side rotations (Silent keeps camera-relative WASD).")
        .defaultValue(MovementCorrectionMode.Silent)
        .build()
    );

    // Misc

    public final Setting<Boolean> useTeamColor = sgMisc.add(new BoolSetting.Builder()
        .name("use-team-color")
        .description("Uses player's team color for rendering things like esp and tracers.")
        .defaultValue(true)
        .build()
    );

    public final Setting<Double> tickWorkBudgetMs = sgMisc.add(new DoubleSetting.Builder()
        .name("tick-work-budget-ms")
        .description("Maximum milliseconds per tick spent on background chunk scans and ESP mesh rebuilds.")
        .defaultValue(2.0)
        .range(0.5, 16.0)
        .sliderRange(0.5, 8.0)
        .decimalPlaces(1)
        .build()
    );

    public final Setting<Boolean> webhookEnabled = sgMisc.add(new BoolSetting.Builder()
        .name("discord-webhook")
        .description("Enables asynchronous Discord webhook alerts for StashFinder and Notifier.")
        .defaultValue(false)
        .build()
    );

    public final Setting<String> webhookUrl = sgMisc.add(new StringSetting.Builder()
        .name("webhook-url")
        .description("Discord webhook URL (https://discord.com/api/webhooks/...).")
        .defaultValue("")
        .visible(webhookEnabled::get)
        .build()
    );

    public List<String> dontShowAgainPrompts = new ArrayList<>();

    public Config() {
        super("config");
    }

    public static Config get() {
        return Systems.get(Config.class);
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();

        tag.putString("version", Psychic.VERSION.toString());
        tag.put("settings", settings.toTag());
        tag.put("dontShowAgainPrompts", listToTag(dontShowAgainPrompts));

        return tag;
    }

    @Override
    public Config fromTag(CompoundTag tag) {
        if (tag.contains("settings")) settings.fromTag(tag.getCompoundOrEmpty("settings"));
        if (tag.contains("dontShowAgainPrompts")) dontShowAgainPrompts = listFromTag(tag, "dontShowAgainPrompts");

        return this;
    }

    private ListTag listToTag(List<String> list) {
        ListTag nbt = new ListTag();
        for (String item : list) nbt.add(StringTag.valueOf(item));
        return nbt;
    }

    private List<String> listFromTag(CompoundTag tag, String key) {
        List<String> list = new ArrayList<>();
        for (Tag item : tag.getListOrEmpty(key)) list.add(item.asString().orElse(""));
        return list;
    }

    public enum RotationSmoothMode {
        Instant,
        Linear,
        Sigmoid
    }

    public enum MovementCorrectionMode {
        Off,
        Strict,
        Silent
    }
}
