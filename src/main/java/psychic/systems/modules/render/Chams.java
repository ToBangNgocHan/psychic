/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style modes (Normal, Fill, Glint, Wireframe, Rainbow),
 * entity category filters, per-category/health/rainbow color modes, and glint overlays.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import psychic.Psychic;
import psychic.events.render.Render3DEvent;
import psychic.renderer.Renderer3D;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.config.Config;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.EntityUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.WireframeEntityRenderer;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.RainbowColors;
import psychic.utils.render.color.SettingColor;

import java.util.Set;

public class Chams extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgFill = settings.createGroup("Fill & Color");
    private final SettingGroup sgEntities = settings.createGroup("Entities");
    private final SettingGroup sgPlayers = settings.createGroup("Players");
    private final SettingGroup sgCrystals = settings.createGroup("Crystals");
    private final SettingGroup sgHand = settings.createGroup("Hand");

    // General

    public final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("RusherHack-style Chams rendering mode.")
        .defaultValue(Mode.Fill)
        .build()
    );

    public final Setting<Boolean> throughWalls = sgGeneral.add(new BoolSetting.Builder()
        .name("through-walls")
        .description("Renders matched entities through walls (XQZ).")
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> glintOverlay = sgGeneral.add(new BoolSetting.Builder()
        .name("glint")
        .description("Adds an animated enchantment glint shimmer over matched entities.")
        .defaultValue(false)
        .visible(() -> mode.get() != Mode.Glint && mode.get() != Mode.Wireframe)
        .build()
    );

    public final Setting<SettingColor> glintColor = sgGeneral.add(new ColorSetting.Builder()
        .name("glint-color")
        .description("Tint color of the enchantment glint shader.")
        .defaultValue(new SettingColor(180, 105, 255, 185))
        .visible(() -> mode.get() == Mode.Glint || (glintOverlay.get() && mode.get() != Mode.Wireframe))
        .build()
    );

    public final Setting<Double> glintSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("glint-speed")
        .description("Animation speed of the glint / rainbow shader.")
        .defaultValue(1.2)
        .range(0.1, 5.0)
        .sliderRange(0.2, 3.0)
        .visible(() -> mode.get() == Mode.Glint || mode.get() == Mode.Rainbow || (glintOverlay.get() && mode.get() != Mode.Wireframe))
        .build()
    );

    public final Setting<Double> glintScale = sgGeneral.add(new DoubleSetting.Builder()
        .name("glint-scale")
        .description("Pattern scale of the glint / rainbow shader.")
        .defaultValue(4.0)
        .range(0.5, 12.0)
        .sliderRange(1.0, 8.0)
        .visible(() -> mode.get() == Mode.Glint || mode.get() == Mode.Rainbow || (glintOverlay.get() && mode.get() != Mode.Wireframe))
        .build()
    );

    public final Setting<Double> glintIntensity = sgGeneral.add(new DoubleSetting.Builder()
        .name("glint-intensity")
        .description("Highlight brightness of the glint shimmer.")
        .defaultValue(1.1)
        .range(0.1, 2.0)
        .sliderRange(0.2, 2.0)
        .visible(() -> mode.get() == Mode.Glint || (glintOverlay.get() && mode.get() != Mode.Wireframe))
        .build()
    );

    // Fill & Color

    public final Setting<ColorMode> colorMode = sgFill.add(new EnumSetting.Builder<ColorMode>()
        .name("color-mode")
        .description("Determines how entity chams colors are chosen.")
        .defaultValue(ColorMode.Static)
        .visible(() -> mode.get() != Mode.Normal && mode.get() != Mode.Rainbow)
        .build()
    );

    public final Setting<SettingColor> fillColor = sgFill.add(new ColorSetting.Builder()
        .name("color")
        .description("Primary fill / shader tint color.")
        .defaultValue(new SettingColor(198, 135, 254, 160))
        .visible(() -> mode.get() != Mode.Normal && (colorMode.get() == ColorMode.Static || mode.get() == Mode.Image || mode.get() == Mode.Rainbow))
        .build()
    );

    public final Setting<Double> fillAlpha = sgFill.add(new DoubleSetting.Builder()
        .name("alpha")
        .description("Opacity multiplier for fill and shader rendering.")
        .defaultValue(0.65)
        .range(0.05, 1.0)
        .sliderRange(0.1, 1.0)
        .visible(() -> mode.get() != Mode.Normal)
        .build()
    );

    public final Setting<Boolean> friendOverride = sgFill.add(new BoolSetting.Builder()
        .name("friend-color")
        .description("Overrides color with your global friend color for friends.")
        .defaultValue(true)
        .visible(() -> mode.get() != Mode.Normal)
        .build()
    );

    public final Setting<ShapeMode> wireframeShape = sgFill.add(new EnumSetting.Builder<ShapeMode>()
        .name("wireframe-shape")
        .description("How wireframe chams models are drawn.")
        .defaultValue(ShapeMode.Both)
        .visible(() -> mode.get() == Mode.Wireframe)
        .build()
    );

    public final Setting<SettingColor> wireframeLineColor = sgFill.add(new ColorSetting.Builder()
        .name("wireframe-line-color")
        .description("Line color for wireframe chams.")
        .defaultValue(new SettingColor(225, 175, 255, 255))
        .visible(() -> mode.get() == Mode.Wireframe && wireframeShape.get().lines() && colorMode.get() == ColorMode.Static)
        .build()
    );

    private final Setting<SettingColor> playersCategoryColor = sgFill.add(new ColorSetting.Builder()
        .name("players-color")
        .description("Color for enemy players.")
        .defaultValue(new SettingColor(255, 95, 115, 175))
        .visible(() -> mode.get() != Mode.Normal && colorMode.get() == ColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> hostilesCategoryColor = sgFill.add(new ColorSetting.Builder()
        .name("hostiles-color")
        .description("Color for hostile mobs.")
        .defaultValue(new SettingColor(255, 75, 65, 165))
        .visible(() -> mode.get() != Mode.Normal && colorMode.get() == ColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> passivesCategoryColor = sgFill.add(new ColorSetting.Builder()
        .name("passives-color")
        .description("Color for passive animals.")
        .defaultValue(new SettingColor(75, 235, 115, 155))
        .visible(() -> mode.get() != Mode.Normal && colorMode.get() == ColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> neutralsCategoryColor = sgFill.add(new ColorSetting.Builder()
        .name("neutrals-color")
        .description("Color for neutral / water / ambient mobs.")
        .defaultValue(new SettingColor(255, 210, 80, 155))
        .visible(() -> mode.get() != Mode.Normal && colorMode.get() == ColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> crystalsCategoryColor = sgFill.add(new ColorSetting.Builder()
        .name("crystals-color")
        .description("Color for End Crystals.")
        .defaultValue(new SettingColor(200, 110, 255, 195))
        .visible(() -> mode.get() != Mode.Normal && colorMode.get() == ColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> miscCategoryColor = sgFill.add(new ColorSetting.Builder()
        .name("misc-color")
        .description("Color for vehicles, items, projectiles, and other entities.")
        .defaultValue(new SettingColor(145, 215, 255, 155))
        .visible(() -> mode.get() != Mode.Normal && colorMode.get() == ColorMode.EntityType)
        .build()
    );

    // Entities (RusherHack category toggles + optional custom list)

    public final Setting<FilterMode> filterMode = sgEntities.add(new EnumSetting.Builder<FilterMode>()
        .name("filter-mode")
        .description("Choose between RusherHack entity categories or a custom entity type list.")
        .defaultValue(FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterPlayers = sgEntities.add(new BoolSetting.Builder()
        .name("players")
        .description("Applies chams to players.")
        .defaultValue(true)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterSelf = sgEntities.add(new BoolSetting.Builder()
        .name("self")
        .description("Applies chams to yourself.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories && filterPlayers.get())
        .build()
    );

    public final Setting<Boolean> filterHostiles = sgEntities.add(new BoolSetting.Builder()
        .name("hostiles")
        .description("Applies chams to hostile mobs.")
        .defaultValue(true)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterPassives = sgEntities.add(new BoolSetting.Builder()
        .name("passives")
        .description("Applies chams to passive animals.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterNeutrals = sgEntities.add(new BoolSetting.Builder()
        .name("neutrals")
        .description("Applies chams to ambient and water mobs.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterVehicles = sgEntities.add(new BoolSetting.Builder()
        .name("vehicles")
        .description("Applies chams to boats, minecarts, and rideable vehicles.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterItems = sgEntities.add(new BoolSetting.Builder()
        .name("items")
        .description("Applies chams to dropped items.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterProjectiles = sgEntities.add(new BoolSetting.Builder()
        .name("projectiles")
        .description("Applies chams to arrows, pearls, tridents, and other projectiles.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterEndCrystals = sgEntities.add(new BoolSetting.Builder()
        .name("end-crystals")
        .description("Applies chams to End Crystals.")
        .defaultValue(true)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Boolean> filterOthers = sgEntities.add(new BoolSetting.Builder()
        .name("others")
        .description("Applies chams to all other misc entities.")
        .defaultValue(false)
        .visible(() -> filterMode.get() == FilterMode.Categories)
        .build()
    );

    public final Setting<Set<EntityType<?>>> entities = sgEntities.add(new EntityTypeListSetting.Builder()
        .name("custom-entities")
        .description("Custom entity types when Filter Mode is set to Custom.")
        .onlyAttackable()
        .visible(() -> filterMode.get() == FilterMode.Custom)
        .build()
    );

    public final Setting<Boolean> ignoreSelfDepth = sgEntities.add(new BoolSetting.Builder()
        .name("ignore-self")
        .description("Ignores yourself in Custom filter mode.")
        .defaultValue(true)
        .visible(() -> filterMode.get() == FilterMode.Custom)
        .build()
    );

    // Players

    public final Setting<Boolean> players = sgPlayers.add(new BoolSetting.Builder()
        .name("players")
        .description("Enables dedicated model tweaks for players.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> ignoreSelf = sgPlayers.add(new BoolSetting.Builder()
        .name("ignore-self")
        .description("Ignores yourself when tweaking player models.")
        .defaultValue(false)
        .visible(players::get)
        .build()
    );

    public final Setting<Boolean> playersTexture = sgPlayers.add(new BoolSetting.Builder()
        .name("texture")
        .description("Enables player model textures.")
        .defaultValue(false)
        .visible(players::get)
        .build()
    );

    public final Setting<SettingColor> playersColor = sgPlayers.add(new ColorSetting.Builder()
        .name("color")
        .description("The color of player models.")
        .defaultValue(new SettingColor(198, 135, 254, 150))
        .visible(players::get)
        .build()
    );

    public final Setting<Double> playersScale = sgPlayers.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Players scale.")
        .defaultValue(1.0)
        .min(0.0)
        .visible(players::get)
        .build()
    );

    // Crystals

    public final Setting<Boolean> crystals = sgCrystals.add(new BoolSetting.Builder()
        .name("crystals")
        .description("Enables model tweaks for End Crystals.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Double> crystalsScale = sgCrystals.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Crystal scale.")
        .defaultValue(0.6)
        .min(0)
        .visible(crystals::get)
        .build()
    );

    public final Setting<Double> crystalsBounce = sgCrystals.add(new DoubleSetting.Builder()
        .name("bounce")
        .description("How high crystals bounce.")
        .defaultValue(0.6)
        .min(0.0)
        .visible(crystals::get)
        .build()
    );

    public final Setting<Double> crystalsRotationSpeed = sgCrystals.add(new DoubleSetting.Builder()
        .name("rotation-speed")
        .description("Multiplies the rotation speed of the crystal.")
        .defaultValue(0.3)
        .min(0)
        .visible(crystals::get)
        .build()
    );

    public final Setting<Boolean> crystalsTexture = sgCrystals.add(new BoolSetting.Builder()
        .name("texture")
        .description("Whether to render crystal model textures.")
        .defaultValue(true)
        .visible(crystals::get)
        .build()
    );

    public final Setting<SettingColor> crystalsColor = sgCrystals.add(new ColorSetting.Builder()
        .name("crystal-color")
        .description("The color of the End Crystal.")
        .defaultValue(new SettingColor(198, 135, 254, 255))
        .visible(crystals::get)
        .build()
    );

    public final Setting<Boolean> crystalsWireframe = sgCrystals.add(new BoolSetting.Builder()
        .name("wireframe")
        .description("Draws a crisp wireframe outline around End Crystals.")
        .defaultValue(false)
        .visible(crystals::get)
        .build()
    );

    // Hand

    public final Setting<Boolean> hand = sgHand.add(new BoolSetting.Builder()
        .name("enabled")
        .description("Enables tweaks of hand rendering.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> handTexture = sgHand.add(new BoolSetting.Builder()
        .name("texture")
        .description("Whether to render hand textures.")
        .defaultValue(false)
        .visible(hand::get)
        .build()
    );

    public final Setting<SettingColor> handColor = sgHand.add(new ColorSetting.Builder()
        .name("hand-color")
        .description("The color of your hand.")
        .defaultValue(new SettingColor(198, 135, 254, 150))
        .visible(hand::get)
        .build()
    );

    public final Setting<Boolean> handRainbow = sgHand.add(new BoolSetting.Builder()
        .name("rainbow")
        .description("Uses animated global rainbow color for your hand.")
        .defaultValue(false)
        .visible(hand::get)
        .build()
    );

    public static final Identifier BLANK = Psychic.identifier("textures/blank.png");

    private final Color tempColor = new Color();
    private final Color tempSide = new Color();
    private final Color tempLine = new Color();

    public Chams() {
        super(Categories.Render, "chams", "RusherHack-style model chams (Normal, Fill, Glint, Wireframe, Rainbow, Image).");
    }

    public boolean matchesEntity(Entity entity) {
        if (entity == null) return false;

        if (filterMode.get() == FilterMode.Custom) {
            if (entity == mc.player && ignoreSelfDepth.get()) return false;
            return entities.get().contains(entity.getType());
        }

        if (entity instanceof Player) {
            if (entity == mc.player) return filterPlayers.get() && filterSelf.get();
            return filterPlayers.get();
        }
        if (entity instanceof EndCrystal) return filterEndCrystals.get();
        if (entity instanceof ItemEntity) return filterItems.get();
        if (entity instanceof Projectile) return filterProjectiles.get();
        if (entity instanceof AbstractBoat || EntityUtils.isRideable(entity.getType())) return filterVehicles.get();
        if (entity instanceof Enemy || entity.getType().getCategory() == MobCategory.MONSTER) return filterHostiles.get();

        MobCategory cat = entity.getType().getCategory();
        if (cat == MobCategory.CREATURE) return filterPassives.get();
        if (cat == MobCategory.AMBIENT || cat == MobCategory.WATER_AMBIENT || cat == MobCategory.WATER_CREATURE
            || cat == MobCategory.UNDERGROUND_WATER_CREATURE || cat == MobCategory.AXOLOTLS) {
            return filterNeutrals.get();
        }

        return filterOthers.get();
    }

    public boolean shouldRender(Entity entity) {
        if (!isActive() || !throughWalls.get()) return false;
        Mode m = mode.get();
        if (m != Mode.Normal && m != Mode.Fill) return false;
        return matchesEntity(entity);
    }

    public boolean shouldFillModel(Entity entity) {
        return isActive() && mode.get() == Mode.Fill && matchesEntity(entity);
    }

    public boolean isShader() {
        if (!isActive()) return false;
        Mode m = mode.get();
        if (m == Mode.Image || m == Mode.Glint || m == Mode.Rainbow) return true;
        if (m == Mode.Fill) return true; // handles glint overlay & non-living entities cleanly
        return m == Mode.Normal && glintOverlay.get();
    }

    public boolean shouldDrawShader(Entity entity) {
        if (!isShader() || !matchesEntity(entity)) return false;
        Mode m = mode.get();
        if (m == Mode.Fill) {
            // Living entities & crystals are filled directly via model tint; shader runs for glint overlay or non-living entities.
            boolean handledByModel = entity instanceof LivingEntity || entity instanceof EndCrystal;
            return glintOverlay.get() || !handledByModel;
        }
        return true;
    }

    public boolean forceRender() {
        return isActive() && (throughWalls.get() || isShader());
    }

    public int getShaderPassMode() {
        return switch (mode.get()) {
            case Image -> 0;
            case Glint -> 1;
            case Rainbow -> 3;
            case Normal -> 1; // Normal only enters shader when glintOverlay is enabled
            case Fill -> glintOverlay.get() ? 1 : 2;
            default -> 2;
        };
    }

    public Color getEntityColor(Entity entity) {
        if (friendOverride.get() && entity instanceof Player player && Friends.get().isFriend(player)) {
            Color fc = Config.get().friendColor.get();
            return tempColor.set(fc.r, fc.g, fc.b, scaleAlpha(fc.a));
        }

        Color base = switch (colorMode.get()) {
            case Static -> fillColor.get();
            case Rainbow -> RainbowColors.GLOBAL;
            case Health -> EntityUtils.getColorFromHealth(entity, fillColor.get());
            case EntityType -> getCategoryColor(entity);
        };

        return tempColor.set(base.r, base.g, base.b, scaleAlpha(base.a));
    }

    public Color getHandColor() {
        if (handRainbow.get()) {
            Color r = RainbowColors.GLOBAL;
            return tempColor.set(r.r, r.g, r.b, handColor.get().a);
        }
        return handColor.get();
    }

    private Color getCategoryColor(Entity entity) {
        if (entity instanceof Player player) return PlayerUtils.getPlayerColor(player, playersCategoryColor.get());
        if (entity instanceof EndCrystal) return crystalsCategoryColor.get();
        if (entity instanceof Enemy || entity.getType().getCategory() == MobCategory.MONSTER) return hostilesCategoryColor.get();
        MobCategory cat = entity.getType().getCategory();
        if (cat == MobCategory.CREATURE) return passivesCategoryColor.get();
        if (cat == MobCategory.AMBIENT || cat == MobCategory.WATER_AMBIENT || cat == MobCategory.WATER_CREATURE
            || cat == MobCategory.UNDERGROUND_WATER_CREATURE || cat == MobCategory.AXOLOTLS) {
            return neutralsCategoryColor.get();
        }
        return miscCategoryColor.get();
    }

    private int scaleAlpha(int baseAlpha) {
        return Math.max(0, Math.min(255, (int) Math.round(baseAlpha * fillAlpha.get())));
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.level == null) return;

        boolean wireframeMode = mode.get() == Mode.Wireframe;
        boolean crystalWire = crystals.get() && crystalsWireframe.get();
        if (!wireframeMode && !crystalWire) return;

        Renderer3D targetRenderer = throughWalls.get() ? event.renderer : event.depthRenderer;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) continue;
            if (!EntityUtils.isInRenderDistance(entity)) continue;

            if (wireframeMode && matchesEntity(entity)) {
                Color base = getEntityColor(entity);
                tempSide.set(base);
                if (colorMode.get() == ColorMode.Static) {
                    tempLine.set(wireframeLineColor.get());
                } else {
                    tempLine.set(base.r, base.g, base.b, 255);
                }

                double scale = 1.0;
                if (entity instanceof Player && players.get() && (entity != mc.player || !ignoreSelf.get())) {
                    scale = playersScale.get();
                } else if (entity instanceof EndCrystal && crystals.get()) {
                    scale = crystalsScale.get();
                }

                WireframeEntityRenderer.render(event, targetRenderer, entity, scale, tempSide, tempLine, wireframeShape.get());
            } else if (crystalWire && entity instanceof EndCrystal) {
                Color cc = crystalsColor.get();
                tempLine.set(cc.r, cc.g, cc.b, 255);
                tempSide.set(cc.r, cc.g, cc.b, Math.min(80, cc.a));
                WireframeEntityRenderer.render(event, targetRenderer, entity, crystalsScale.get(), tempSide, tempLine, ShapeMode.Lines);
            }
        }
    }

    @Override
    public String getInfoString() {
        return mode.get().name();
    }

    public enum Mode {
        Normal,
        Fill,
        Glint,
        Wireframe,
        Rainbow,
        Image
    }

    public enum ColorMode {
        Static,
        EntityType,
        Rainbow,
        Health;

        @Override
        public String toString() {
            return this == EntityType ? "Entity Type" : super.toString();
        }
    }

    public enum FilterMode {
        Categories,
        Custom
    }
}
