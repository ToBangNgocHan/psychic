/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style ESP features: Shader fill patterns (Flat/Dots/Lines/Grid),
 * RainbowGradient & Outline Fade, CSGO 2D boxes (Thickness, Outline, Corners, Square, HealthBar),
 * ItemNames labels, mob-spawn Light ESP, and underground Tunnel ESP.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import org.joml.Vector3d;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.Fonts;
import psychic.renderer.Renderer2D;
import psychic.renderer.Renderer3D;
import psychic.renderer.ShapeMode;
import psychic.renderer.text.TextRenderer;
import psychic.renderer.text.VanillaTextRenderer;
import psychic.settings.*;
import psychic.systems.config.Config;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.EntityUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.WireframeEntityRenderer;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.RainbowColors;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class ESP extends Module {
    private static final Color CSGO_OUTLINE_COLOR = new Color(0, 0, 0, 215);
    private static final Color ITEM_BG_COLOR = new Color(14, 16, 24, 155);
    private static final Color ABSORPTION_COLOR = new Color(255, 215, 70, 240);
    private static final int MAX_LIGHT_MARKERS = 1500;
    private static final int MAX_TUNNEL_BOXES = 800;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgShader = settings.createGroup("Shader Settings");
    private final SettingGroup sgCsgo = settings.createGroup("CSGO");
    private final SettingGroup sgItemNames = settings.createGroup("Item Names");
    private final SettingGroup sgLight = settings.createGroup("Light");
    private final SettingGroup sgTunnels = settings.createGroup("Tunnels");
    private final SettingGroup sgColors = settings.createGroup("Colors");

    // General

    public final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Rendering mode.")
        .defaultValue(Mode.Shader)
        .build()
    );

    public final Setting<Boolean> throughWalls = sgGeneral.add(new BoolSetting.Builder()
        .name("through-walls")
        .description("Renders 3D Box/Wireframe ESP through walls.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Box || mode.get() == Mode.Wireframe)
        .build()
    );

    public final Setting<Boolean> highlightTarget = sgGeneral.add(new BoolSetting.Builder()
        .name("highlight-target")
        .description("Highlights the currently targeted entity differently.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> targetHitbox = sgGeneral.add(new BoolSetting.Builder()
        .name("target-hitbox")
        .description("Draws the hitbox of the target entity.")
        .defaultValue(true)
        .visible(highlightTarget::get)
        .build()
    );

    public final Setting<Boolean> ignoreSelf = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-self")
        .description("Ignores yourself when drawing ESP.")
        .defaultValue(true)
        .build()
    );

    public final Setting<ShapeMode> shapeMode = sgGeneral.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the shapes are rendered.")
        .visible(() -> mode.get() != Mode.Glow)
        .defaultValue(ShapeMode.Both)
        .build()
    );

    public final Setting<Double> fillOpacity = sgGeneral.add(new DoubleSetting.Builder()
        .name("fill-opacity")
        .description("The opacity of the shape fill.")
        .visible(() -> shapeMode.get() != ShapeMode.Lines && mode.get() != Mode.Glow)
        .defaultValue(0.3)
        .range(0, 1)
        .sliderMax(1)
        .build()
    );

    private final Setting<Double> fadeDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("fade-distance")
        .description("The distance from an entity where the color begins to fade.")
        .defaultValue(3)
        .min(0)
        .sliderMax(12)
        .build()
    );

    private final Setting<Set<EntityType<?>>> entities = sgGeneral.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Select specific entities.")
        .defaultValue(EntityTypes.PLAYER)
        .build()
    );

    // Shader Settings (RusherHack style)

    public final Setting<Integer> outlineWidth = sgShader.add(new IntSetting.Builder()
        .name("outline-width")
        .description("The width of the shader outline.")
        .visible(() -> mode.get() == Mode.Shader)
        .defaultValue(2)
        .range(1, 10)
        .sliderRange(1, 5)
        .build()
    );

    public final Setting<Double> outlineFade = sgShader.add(new DoubleSetting.Builder()
        .name("outline-fade")
        .description("Controls outline edge softness (0 = crisp solid outline, 1 = soft radial fade).")
        .visible(() -> mode.get() == Mode.Shader)
        .decimalPlaces(2)
        .defaultValue(0.65)
        .range(0.0, 1.0)
        .sliderRange(0.0, 1.0)
        .build()
    );

    public final Setting<Double> glowMultiplier = sgShader.add(new DoubleSetting.Builder()
        .name("glow-multiplier")
        .description("Multiplier for the outline glow effect.")
        .visible(() -> mode.get() == Mode.Shader)
        .decimalPlaces(3)
        .defaultValue(3.5)
        .min(0)
        .sliderMax(10)
        .build()
    );

    public final Setting<FillPattern> shaderFillPattern = sgShader.add(new EnumSetting.Builder<FillPattern>()
        .name("fill-pattern")
        .description("RusherHack-style shader fill pattern (Flat, Dots, Lines, Grid).")
        .visible(() -> mode.get() == Mode.Shader && shapeMode.get() != ShapeMode.Lines)
        .defaultValue(FillPattern.Flat)
        .build()
    );

    public final Setting<Double> patternScale = sgShader.add(new DoubleSetting.Builder()
        .name("pattern-scale")
        .description("Pixel spacing for Dots, Lines, and Grid fill patterns.")
        .visible(() -> mode.get() == Mode.Shader && shapeMode.get() != ShapeMode.Lines && shaderFillPattern.get() != FillPattern.Flat)
        .decimalPlaces(1)
        .defaultValue(6.0)
        .range(2.0, 20.0)
        .sliderRange(3.0, 14.0)
        .build()
    );

    public final Setting<Boolean> rainbowGradient = sgShader.add(new BoolSetting.Builder()
        .name("rainbow-gradient")
        .description("Applies an animated rainbow gradient across the shader silhouette.")
        .visible(() -> mode.get() == Mode.Shader)
        .defaultValue(false)
        .build()
    );

    public final Setting<Double> rainbowSpeed = sgShader.add(new DoubleSetting.Builder()
        .name("rainbow-speed")
        .description("Animation speed of the rainbow gradient.")
        .visible(() -> mode.get() == Mode.Shader && rainbowGradient.get())
        .decimalPlaces(2)
        .defaultValue(0.35)
        .range(0.05, 2.0)
        .sliderRange(0.1, 1.5)
        .build()
    );

    public final Setting<Double> rainbowScale = sgShader.add(new DoubleSetting.Builder()
        .name("rainbow-scale")
        .description("Spatial density of the rainbow gradient.")
        .visible(() -> mode.get() == Mode.Shader && rainbowGradient.get())
        .decimalPlaces(2)
        .defaultValue(1.0)
        .range(0.2, 4.0)
        .sliderRange(0.3, 2.5)
        .build()
    );

    public final Setting<Double> sheenIntensity = sgShader.add(new DoubleSetting.Builder()
        .name("sheen-intensity")
        .description("Animated diagonal highlight sheen across shader silhouettes.")
        .visible(() -> mode.get() == Mode.Shader)
        .decimalPlaces(2)
        .defaultValue(0.25)
        .range(0.0, 1.0)
        .sliderRange(0.0, 1.0)
        .build()
    );

    public final Setting<Double> sheenSpeed = sgShader.add(new DoubleSetting.Builder()
        .name("sheen-speed")
        .description("Speed of the animated shader sheen.")
        .visible(() -> mode.get() == Mode.Shader && sheenIntensity.get() > 0.0)
        .decimalPlaces(2)
        .defaultValue(0.45)
        .range(0.05, 3.0)
        .sliderRange(0.1, 2.0)
        .build()
    );

    // CSGO Settings (RusherHack style)

    public final Setting<CsgoStyle> csgoStyle = sgCsgo.add(new EnumSetting.Builder<CsgoStyle>()
        .name("style")
        .description("Full rectangle or corner brackets.")
        .visible(() -> mode.get() == Mode.Csgo)
        .defaultValue(CsgoStyle.Corners)
        .build()
    );

    public final Setting<Double> csgoThickness = sgCsgo.add(new DoubleSetting.Builder()
        .name("thickness")
        .description("Line thickness in pixels.")
        .visible(() -> mode.get() == Mode.Csgo)
        .decimalPlaces(1)
        .defaultValue(1.5)
        .range(1.0, 5.0)
        .sliderRange(1.0, 4.0)
        .build()
    );

    public final Setting<Boolean> csgoOutline = sgCsgo.add(new BoolSetting.Builder()
        .name("outline")
        .description("Draws a crisp 1px dark outline around CSGO strokes.")
        .visible(() -> mode.get() == Mode.Csgo)
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> csgoSquare = sgCsgo.add(new BoolSetting.Builder()
        .name("square")
        .description("Normalizes the CSGO box into a centered square.")
        .visible(() -> mode.get() == Mode.Csgo)
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> csgoHealthBar = sgCsgo.add(new BoolSetting.Builder()
        .name("health-bar")
        .description("Draws a vertical health bar next to living entities.")
        .visible(() -> mode.get() == Mode.Csgo)
        .defaultValue(true)
        .build()
    );

    public final Setting<Boolean> csgoNametag = sgCsgo.add(new BoolSetting.Builder()
        .name("nametag")
        .description("Draws a compact name and distance tag above CSGO boxes.")
        .visible(() -> mode.get() == Mode.Csgo)
        .defaultValue(false)
        .build()
    );

    // Item Names (RusherHack style)

    public final Setting<Boolean> itemNames = sgItemNames.add(new BoolSetting.Builder()
        .name("enabled")
        .description("Draws floating item names above dropped items.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> itemNameCustomFont = sgItemNames.add(new BoolSetting.Builder()
        .name("custom-font")
        .description("Uses Psychic's custom font instead of the vanilla Minecraft font.")
        .defaultValue(true)
        .visible(itemNames::get)
        .build()
    );

    public final Setting<Double> itemNameScale = sgItemNames.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Text scale for dropped item labels.")
        .defaultValue(1.0)
        .range(0.5, 2.5)
        .sliderRange(0.6, 1.8)
        .visible(itemNames::get)
        .build()
    );

    public final Setting<Boolean> itemNameShowCount = sgItemNames.add(new BoolSetting.Builder()
        .name("show-count")
        .description("Shows stack count next to stacked dropped items.")
        .defaultValue(true)
        .visible(itemNames::get)
        .build()
    );

    public final Setting<Boolean> itemNameBackground = sgItemNames.add(new BoolSetting.Builder()
        .name("background")
        .description("Draws a dark translucent pill behind item names.")
        .defaultValue(true)
        .visible(itemNames::get)
        .build()
    );

    public final Setting<Double> itemNameMaxDistance = sgItemNames.add(new DoubleSetting.Builder()
        .name("max-distance")
        .description("Maximum distance to render dropped item labels.")
        .defaultValue(48.0)
        .range(8.0, 128.0)
        .sliderRange(16.0, 96.0)
        .visible(itemNames::get)
        .build()
    );

    public final Setting<SettingColor> itemNameColor = sgItemNames.add(new ColorSetting.Builder()
        .name("color")
        .description("Text color for dropped item names.")
        .defaultValue(new SettingColor(255, 255, 255, 255))
        .visible(itemNames::get)
        .build()
    );

    // Light ESP (RusherHack style mob-spawn light overlay)

    public final Setting<Boolean> lightEsp = sgLight.add(new BoolSetting.Builder()
        .name("enabled")
        .description("Highlights blocks where hostile mobs can spawn based on light level.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Integer> lightLevel = sgLight.add(new IntSetting.Builder()
        .name("level")
        .description("Maximum block light level required for mob spawning (0 for modern MC, 7 for legacy).")
        .defaultValue(0)
        .range(0, 15)
        .sliderRange(0, 7)
        .visible(lightEsp::get)
        .build()
    );

    public final Setting<Integer> lightRange = sgLight.add(new IntSetting.Builder()
        .name("range")
        .description("Horizontal scan radius for Light ESP.")
        .defaultValue(12)
        .range(4, 24)
        .sliderRange(6, 20)
        .visible(lightEsp::get)
        .build()
    );

    public final Setting<Boolean> lightThroughWalls = sgLight.add(new BoolSetting.Builder()
        .name("through-walls")
        .description("Renders light spawn markers through walls.")
        .defaultValue(false)
        .visible(lightEsp::get)
        .build()
    );

    public final Setting<LightStyle> lightStyle = sgLight.add(new EnumSetting.Builder<LightStyle>()
        .name("style")
        .description("Marker style drawn on spawnable block surfaces.")
        .defaultValue(LightStyle.Cross)
        .visible(lightEsp::get)
        .build()
    );

    public final Setting<SettingColor> lightSpawnColor = sgLight.add(new ColorSetting.Builder()
        .name("spawn-color")
        .description("Color for blocks where mobs can spawn anytime (day & night).")
        .defaultValue(new SettingColor(255, 65, 65, 200))
        .visible(lightEsp::get)
        .build()
    );

    public final Setting<SettingColor> lightNightColor = sgLight.add(new ColorSetting.Builder()
        .name("night-color")
        .description("Color for blocks where mobs can only spawn at night.")
        .defaultValue(new SettingColor(255, 215, 55, 180))
        .visible(lightEsp::get)
        .build()
    );

    // Tunnels ESP (RusherHack style underground tunnel & shaft finder)

    public final Setting<Boolean> tunnels = sgTunnels.add(new BoolSetting.Builder()
        .name("enabled")
        .description("Detects and highlights underground 1x2 tunnels and vertical 1x1 shafts.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Integer> tunnelRange = sgTunnels.add(new IntSetting.Builder()
        .name("range")
        .description("Horizontal scan radius for Tunnel ESP.")
        .defaultValue(32)
        .range(12, 64)
        .sliderRange(16, 48)
        .visible(tunnels::get)
        .build()
    );

    public final Setting<Integer> tunnelStrictness = sgTunnels.add(new IntSetting.Builder()
        .name("strictness")
        .description("Minimum consecutive enclosed 1x2 blocks required to classify as a tunnel.")
        .defaultValue(2)
        .range(1, 5)
        .sliderRange(1, 5)
        .visible(tunnels::get)
        .build()
    );

    public final Setting<Boolean> tunnelVertical = sgTunnels.add(new BoolSetting.Builder()
        .name("vertical")
        .description("Also detects vertical 1x1 shafts.")
        .defaultValue(true)
        .visible(tunnels::get)
        .build()
    );

    public final Setting<Integer> tunnelVerticalMinHeight = sgTunnels.add(new IntSetting.Builder()
        .name("vertical-min-height")
        .description("Minimum height of a 1x1 vertical shaft.")
        .defaultValue(8)
        .range(4, 32)
        .sliderRange(4, 20)
        .visible(() -> tunnels.get() && tunnelVertical.get())
        .build()
    );

    public final Setting<ShapeMode> tunnelShapeMode = sgTunnels.add(new EnumSetting.Builder<ShapeMode>()
        .name("render")
        .description("How tunnel boxes are rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(tunnels::get)
        .build()
    );

    public final Setting<Double> tunnelOpacity = sgTunnels.add(new DoubleSetting.Builder()
        .name("opacity")
        .description("Fill opacity of tunnel boxes.")
        .defaultValue(0.22)
        .range(0.0, 1.0)
        .sliderRange(0.05, 0.8)
        .visible(() -> tunnels.get() && tunnelShapeMode.get() != ShapeMode.Lines)
        .build()
    );

    public final Setting<SettingColor> tunnelColor = sgTunnels.add(new ColorSetting.Builder()
        .name("color")
        .description("Highlight color for detected tunnels.")
        .defaultValue(new SettingColor(95, 225, 255, 210))
        .visible(tunnels::get)
        .build()
    );

    // Colors

    public final Setting<ESPColorMode> colorMode = sgColors.add(new EnumSetting.Builder<ESPColorMode>()
        .name("color-mode")
        .description("Determines the colors used for entities.")
        .defaultValue(ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> staticColor = sgColors.add(new ColorSetting.Builder()
        .name("static-color")
        .description("Single uniform color when Color Mode is Static.")
        .defaultValue(new SettingColor(145, 195, 255, 255))
        .visible(() -> colorMode.get() == ESPColorMode.Static)
        .build()
    );

    public final Setting<Boolean> friendOverride = sgColors.add(new BoolSetting.Builder()
        .name("show-friend-colors")
        .description("Whether to override the color of friends with your global friend color.")
        .defaultValue(true)
        .visible(() -> colorMode.get() != ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> nonLivingEntityColor = sgColors.add(new ColorSetting.Builder()
        .name("non-living-entity-color")
        .description("The color used for non-living entities such as dropped items.")
        .defaultValue(new SettingColor(25, 25, 25))
        .visible(() -> colorMode.get() == ESPColorMode.Health)
        .build()
    );

    private final Setting<SettingColor> playersColor = sgColors.add(new ColorSetting.Builder()
        .name("players-color")
        .description("The other player's color.")
        .defaultValue(new SettingColor(255, 255, 255))
        .visible(() -> colorMode.get() == ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> animalsColor = sgColors.add(new ColorSetting.Builder()
        .name("animals-color")
        .description("The animal's color.")
        .defaultValue(new SettingColor(25, 255, 25, 255))
        .visible(() -> colorMode.get() == ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> waterAnimalsColor = sgColors.add(new ColorSetting.Builder()
        .name("water-animals-color")
        .description("The water animal's color.")
        .defaultValue(new SettingColor(25, 25, 255, 255))
        .visible(() -> colorMode.get() == ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> monstersColor = sgColors.add(new ColorSetting.Builder()
        .name("monsters-color")
        .description("The monster's color.")
        .defaultValue(new SettingColor(255, 25, 25, 255))
        .visible(() -> colorMode.get() == ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> ambientColor = sgColors.add(new ColorSetting.Builder()
        .name("ambient-color")
        .description("The ambient's color.")
        .defaultValue(new SettingColor(25, 25, 25, 255))
        .visible(() -> colorMode.get() == ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> miscColor = sgColors.add(new ColorSetting.Builder()
        .name("misc-color")
        .description("The misc color.")
        .defaultValue(new SettingColor(175, 175, 175, 255))
        .visible(() -> colorMode.get() == ESPColorMode.EntityType)
        .build()
    );

    private final Setting<SettingColor> targetColor = sgColors.add(new ColorSetting.Builder()
        .name("target-color")
        .description("The target color.")
        .defaultValue(new SettingColor(200, 200, 200, 255))
        .visible(highlightTarget::get)
        .build()
    );

    private final Setting<SettingColor> targetHitboxColor = sgColors.add(new ColorSetting.Builder()
        .name("target-hitbox-color")
        .description("The target hitbox color.")
        .defaultValue(new SettingColor(100, 200, 200, 255))
        .visible(() -> highlightTarget.get() && targetHitbox.get())
        .build()
    );

    private final Color lineColor = new Color();
    private final Color sideColor = new Color();
    private final Color baseColor = new Color();
    private final Color healthBarColor = new Color();

    private final Vector3d pos1 = new Vector3d();
    private final Vector3d pos2 = new Vector3d();
    private final Vector3d pos = new Vector3d();

    private final List<LightMarker> lightMarkers = new ArrayList<>();
    private final List<AABB> tunnelBoxes = new ArrayList<>();
    private final List<CsgoTag> csgoTags = new ArrayList<>();
    private final BlockPos.MutableBlockPos scanPos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos scanBelow = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos scanAbove = new BlockPos.MutableBlockPos();

    private int lightScanCooldown;
    private int tunnelScanCooldown;
    private int lastLightX, lastLightY, lastLightZ;
    private int lastTunnelX, lastTunnelY, lastTunnelZ;
    private int count;

    public ESP() {
        super(Categories.Render, "esp", "RusherHack-style ESP (Shader, Box, CSGO, Wireframe, Glow, ItemNames, Light & Tunnels).");
    }

    @Override
    public void onActivate() {
        lightScanCooldown = 0;
        tunnelScanCooldown = 0;
    }

    @Override
    public void onDeactivate() {
        lightMarkers.clear();
        tunnelBoxes.clear();
        csgoTags.clear();
    }

    // Background throttled scans for Light ESP & Tunnel ESP

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) {
            lightMarkers.clear();
            tunnelBoxes.clear();
            return;
        }

        int px = mc.player.getBlockX();
        int py = mc.player.getBlockY();
        int pz = mc.player.getBlockZ();

        if (lightEsp.get()) {
            boolean moved = Math.abs(px - lastLightX) + Math.abs(py - lastLightY) + Math.abs(pz - lastLightZ) >= 2;
            if (lightScanCooldown <= 0 || moved) {
                scanLightSpots(px, py, pz);
                lastLightX = px;
                lastLightY = py;
                lastLightZ = pz;
                lightScanCooldown = 5;
            } else {
                lightScanCooldown--;
            }
        } else if (!lightMarkers.isEmpty()) {
            lightMarkers.clear();
        }

        if (tunnels.get()) {
            boolean moved = Math.abs(px - lastTunnelX) + Math.abs(py - lastTunnelY) + Math.abs(pz - lastTunnelZ) >= 4;
            if (tunnelScanCooldown <= 0 || moved) {
                scanTunnels(px, py, pz);
                lastTunnelX = px;
                lastTunnelY = py;
                lastTunnelZ = pz;
                tunnelScanCooldown = 12;
            } else {
                tunnelScanCooldown--;
            }
        } else if (!tunnelBoxes.isEmpty()) {
            tunnelBoxes.clear();
        }
    }

    private void scanLightSpots(int px, int py, int pz) {
        lightMarkers.clear();
        int r = lightRange.get();
        int maxLight = lightLevel.get();
        int minY = Math.max(mc.level.getMinY() + 1, py - 6);
        int maxY = Math.min(mc.level.getMaxY() - 2, py + 6);

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                int x = px + dx;
                int z = pz + dz;

                for (int y = minY; y <= maxY; y++) {
                    scanPos.set(x, y, z);
                    BlockState state = mc.level.getBlockState(scanPos);
                    if (!state.getFluidState().isEmpty() || !state.getCollisionShape(mc.level, scanPos).isEmpty()) continue;

                    scanBelow.set(x, y - 1, z);
                    BlockState below = mc.level.getBlockState(scanBelow);
                    if (!below.isFaceSturdy(mc.level, scanBelow, Direction.UP)) continue;

                    scanAbove.set(x, y + 1, z);
                    BlockState above = mc.level.getBlockState(scanAbove);
                    if (!above.getCollisionShape(mc.level, scanAbove).isEmpty()) continue;

                    int blockLight = mc.level.getBrightness(LightLayer.BLOCK, scanPos);
                    if (blockLight > maxLight) continue;

                    int skyLight = mc.level.getBrightness(LightLayer.SKY, scanPos);
                    lightMarkers.add(new LightMarker(x, y, z, skyLight <= maxLight));
                    if (lightMarkers.size() >= MAX_LIGHT_MARKERS) return;
                }
            }
        }
    }

    private void scanTunnels(int px, int py, int pz) {
        tunnelBoxes.clear();
        int r = tunnelRange.get();
        int strict = tunnelStrictness.get();
        int minY = Math.max(mc.level.getMinY() + 2, py - 16);
        int maxY = Math.min(mc.level.getMaxY() - 4, py + 16);

        // Horizontal 1x2 tunnels along X-axis
        for (int y = minY; y <= maxY; y++) {
            for (int z = pz - r; z <= pz + r; z++) {
                int runStart = Integer.MIN_VALUE;
                int runLen = 0;
                for (int x = px - r; x <= px + r; x++) {
                    if (isTunnelSegmentX(x, y, z)) {
                        if (runLen == 0) runStart = x;
                        runLen++;
                    } else {
                        if (runLen >= strict) {
                            tunnelBoxes.add(new AABB(runStart, y, z, runStart + runLen, y + 2, z + 1));
                            if (tunnelBoxes.size() >= MAX_TUNNEL_BOXES) return;
                        }
                        runLen = 0;
                    }
                }
                if (runLen >= strict) {
                    tunnelBoxes.add(new AABB(runStart, y, z, runStart + runLen, y + 2, z + 1));
                    if (tunnelBoxes.size() >= MAX_TUNNEL_BOXES) return;
                }
            }
        }

        // Horizontal 1x2 tunnels along Z-axis
        for (int y = minY; y <= maxY; y++) {
            for (int x = px - r; x <= px + r; x++) {
                int runStart = Integer.MIN_VALUE;
                int runLen = 0;
                for (int z = pz - r; z <= pz + r; z++) {
                    if (isTunnelSegmentZ(x, y, z)) {
                        if (runLen == 0) runStart = z;
                        runLen++;
                    } else {
                        if (runLen >= strict) {
                            tunnelBoxes.add(new AABB(x, y, runStart, x + 1, y + 2, runStart + runLen));
                            if (tunnelBoxes.size() >= MAX_TUNNEL_BOXES) return;
                        }
                        runLen = 0;
                    }
                }
                if (runLen >= strict) {
                    tunnelBoxes.add(new AABB(x, y, runStart, x + 1, y + 2, runStart + runLen));
                    if (tunnelBoxes.size() >= MAX_TUNNEL_BOXES) return;
                }
            }
        }

        // Vertical 1x1 shafts
        if (tunnelVertical.get()) {
            int minHeight = tunnelVerticalMinHeight.get();
            int vMinY = Math.max(mc.level.getMinY() + 1, py - 24);
            int vMaxY = Math.min(mc.level.getMaxY() - 2, py + 24);

            for (int x = px - r; x <= px + r; x++) {
                for (int z = pz - r; z <= pz + r; z++) {
                    int runStart = Integer.MIN_VALUE;
                    int runLen = 0;
                    for (int y = vMinY; y <= vMaxY; y++) {
                        if (isVerticalShaftCell(x, y, z)) {
                            if (runLen == 0) runStart = y;
                            runLen++;
                        } else {
                            if (runLen >= minHeight) {
                                tunnelBoxes.add(new AABB(x, runStart, z, x + 1, runStart + runLen, z + 1));
                                if (tunnelBoxes.size() >= MAX_TUNNEL_BOXES) return;
                            }
                            runLen = 0;
                        }
                    }
                    if (runLen >= minHeight) {
                        tunnelBoxes.add(new AABB(x, runStart, z, x + 1, runStart + runLen, z + 1));
                        if (tunnelBoxes.size() >= MAX_TUNNEL_BOXES) return;
                    }
                }
            }
        }
    }

    private boolean isPassableAir(int x, int y, int z) {
        scanPos.set(x, y, z);
        BlockState state = mc.level.getBlockState(scanPos);
        return state.isAir();
    }

    private boolean isSolidWall(int x, int y, int z) {
        scanPos.set(x, y, z);
        BlockState state = mc.level.getBlockState(scanPos);
        return !state.isAir() && state.getFluidState().isEmpty() && state.isSolidRender();
    }

    private boolean isTunnelSegmentX(int x, int y, int z) {
        return isPassableAir(x, y, z)
            && isPassableAir(x, y + 1, z)
            && isSolidWall(x, y - 1, z)
            && isSolidWall(x, y + 2, z)
            && isSolidWall(x, y, z - 1)
            && isSolidWall(x, y + 1, z - 1)
            && isSolidWall(x, y, z + 1)
            && isSolidWall(x, y + 1, z + 1);
    }

    private boolean isTunnelSegmentZ(int x, int y, int z) {
        return isPassableAir(x, y, z)
            && isPassableAir(x, y + 1, z)
            && isSolidWall(x, y - 1, z)
            && isSolidWall(x, y + 2, z)
            && isSolidWall(x - 1, y, z)
            && isSolidWall(x - 1, y + 1, z)
            && isSolidWall(x + 1, y, z)
            && isSolidWall(x + 1, y + 1, z);
    }

    private boolean isVerticalShaftCell(int x, int y, int z) {
        return isPassableAir(x, y, z)
            && isSolidWall(x - 1, y, z)
            && isSolidWall(x + 1, y, z)
            && isSolidWall(x, y, z - 1)
            && isSolidWall(x, y, z + 1);
    }

    // 3D Rendering (Box, Wireframe, Light ESP, Tunnel ESP)

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.level == null) return;

        if (lightEsp.get() && !lightMarkers.isEmpty()) {
            renderLightMarkers(event);
        }

        if (tunnels.get() && !tunnelBoxes.isEmpty()) {
            renderTunnels(event);
        }

        if (mode.get() == Mode._2D || mode.get() == Mode.Csgo) return;

        count = 0;

        Entity target = null;
        if (highlightTarget.get() && targetHitbox.get() && mc.hitResult instanceof EntityHitResult hr)
            target = hr.getEntity();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (target != entity && shouldSkip(entity)) continue;
            if (target == entity || mode.get() == Mode.Box || mode.get() == Mode.Wireframe)
                drawBoundingBox(event, entity);
            count++;
        }
    }

    private void renderLightMarkers(Render3DEvent event) {
        Renderer3D r = lightThroughWalls.get() ? event.renderer : event.depthRenderer;
        LightStyle style = lightStyle.get();

        for (LightMarker m : lightMarkers) {
            Color c = m.alwaysSpawn ? lightSpawnColor.get() : lightNightColor.get();
            double y = m.y + 0.03;

            if (style == LightStyle.Quad || style == LightStyle.Both) {
                sideColor.set(c.r, c.g, c.b, Math.max(20, c.a / 3));
                r.quadHorizontal(m.x + 0.05, y, m.z + 0.05, m.x + 0.95, m.z + 0.95, sideColor);
            }
            if (style == LightStyle.Cross || style == LightStyle.Both) {
                r.line(m.x + 0.1, y, m.z + 0.1, m.x + 0.9, y, m.z + 0.9, c);
                r.line(m.x + 0.9, y, m.z + 0.1, m.x + 0.1, y, m.z + 0.9, c);
            }
        }
    }

    private void renderTunnels(Render3DEvent event) {
        Color c = tunnelColor.get();
        lineColor.set(c);
        sideColor.set(c.r, c.g, c.b, (int) Math.round(c.a * tunnelOpacity.get()));
        ShapeMode sm = tunnelShapeMode.get();

        for (AABB box : tunnelBoxes) {
            event.renderer.box(box, sideColor, lineColor, sm, 0);
        }
    }

    private void drawBoundingBox(Render3DEvent event, Entity entity) {
        Color color = getColor(entity);
        if (color != null) {
            lineColor.set(color);
            sideColor.set(color).a((int) (sideColor.a * fillOpacity.get()));
        }

        Renderer3D targetRenderer = throughWalls.get() ? event.renderer : event.depthRenderer;

        if (mode.get() == Mode.Wireframe) {
            WireframeEntityRenderer.render(event, targetRenderer, entity, 1, sideColor, lineColor, shapeMode.get());
        }

        boolean target = drawAsTarget(entity);

        if (mode.get() == Mode.Box || (targetHitbox.get() && target)) {
            double x = Mth.lerp(event.tickDelta, entity.xOld, entity.getX()) - entity.getX();
            double y = Mth.lerp(event.tickDelta, entity.yOld, entity.getY()) - entity.getY();
            double z = Mth.lerp(event.tickDelta, entity.zOld, entity.getZ()) - entity.getZ();

            ShapeMode shape = shapeMode.get();
            if (target && mode.get() != Mode.Box) shape = ShapeMode.Lines;
            if (target) lineColor.set(targetHitboxColor.get());

            AABB box = entity.getBoundingBox();
            targetRenderer.box(x + box.minX, y + box.minY, z + box.minZ, x + box.maxX, y + box.maxY, z + box.maxZ, sideColor, lineColor, shape, 0);
        }
    }

    // 2D Rendering (2D, CSGO, ItemNames)

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (mc.level == null) return;

        Mode m = mode.get();
        if (m == Mode._2D || m == Mode.Csgo) {
            render2DEntities(event, m == Mode.Csgo);
        }

        if (itemNames.get()) {
            renderItemNames(event);
        }
    }

    private void render2DEntities(Render2DEvent event, boolean csgo) {
        csgoTags.clear();
        Renderer2D.COLOR.begin();
        count = 0;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (shouldSkip(entity)) continue;

            AABB box = entity.getBoundingBox();

            double x = Mth.lerp(event.tickDelta, entity.xOld, entity.getX()) - entity.getX();
            double y = Mth.lerp(event.tickDelta, entity.yOld, entity.getY()) - entity.getY();
            double z = Mth.lerp(event.tickDelta, entity.zOld, entity.getZ()) - entity.getZ();

            pos1.set(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE);
            pos2.set(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE);

            if (checkCorner(box.minX + x, box.minY + y, box.minZ + z, pos1, pos2)) continue;
            if (checkCorner(box.maxX + x, box.minY + y, box.minZ + z, pos1, pos2)) continue;
            if (checkCorner(box.minX + x, box.minY + y, box.maxZ + z, pos1, pos2)) continue;
            if (checkCorner(box.maxX + x, box.minY + y, box.maxZ + z, pos1, pos2)) continue;

            if (checkCorner(box.minX + x, box.maxY + y, box.minZ + z, pos1, pos2)) continue;
            if (checkCorner(box.maxX + x, box.maxY + y, box.minZ + z, pos1, pos2)) continue;
            if (checkCorner(box.minX + x, box.maxY + y, box.maxZ + z, pos1, pos2)) continue;
            if (checkCorner(box.maxX + x, box.maxY + y, box.maxZ + z, pos1, pos2)) continue;

            double x1 = pos1.x;
            double y1 = pos1.y;
            double x2 = pos2.x;
            double y2 = pos2.y;

            if (csgo && csgoSquare.get()) {
                double size = Math.max(x2 - x1, y2 - y1);
                double cx = (x1 + x2) * 0.5;
                double cy = (y1 + y2) * 0.5;
                x1 = cx - size * 0.5;
                x2 = cx + size * 0.5;
                y1 = cy - size * 0.5;
                y2 = cy + size * 0.5;
            }

            Color color = getColor(entity);
            if (color == null) continue;

            lineColor.set(color);
            sideColor.set(color).a((int) (sideColor.a * fillOpacity.get()));

            if (shapeMode.get() != ShapeMode.Lines && sideColor.a > 0) {
                Renderer2D.COLOR.quad(x1, y1, x2 - x1, y2 - y1, sideColor);
            }

            if (csgo) {
                if (shapeMode.get() != ShapeMode.Sides) {
                    drawCsgoBox(x1, y1, x2, y2, lineColor);
                }
                if (csgoHealthBar.get() && entity instanceof LivingEntity living) {
                    drawCsgoHealthBar(x1, y1, y2, living);
                }
                if (csgoNametag.get()) {
                    double dist = Math.round(PlayerUtils.distanceToCamera(entity) * 10.0) / 10.0;
                    String label = entity.getName().getString() + " " + dist + "m";
                    csgoTags.add(new CsgoTag((x1 + x2) * 0.5, y1 - 3.0, label, new Color(lineColor)));
                }
            } else {
                if (shapeMode.get() != ShapeMode.Sides) {
                    Renderer2D.COLOR.line(x1, y1, x1, y2, lineColor);
                    Renderer2D.COLOR.line(x2, y1, x2, y2, lineColor);
                    Renderer2D.COLOR.line(x1, y1, x2, y1, lineColor);
                    Renderer2D.COLOR.line(x1, y2, x2, y2, lineColor);
                }
            }

            count++;
        }

        Renderer2D.COLOR.render();

        if (csgo && !csgoTags.isEmpty()) {
            TextRenderer text = TextRenderer.get();
            text.begin(event.graphics, 0.85, false, false);
            for (CsgoTag tag : csgoTags) {
                double tw = text.getWidth(tag.label, true);
                double th = text.getHeight(true);
                text.render(tag.label, tag.cx - tw * 0.5, tag.topY - th, tag.color, true);
            }
            text.end();
        }
    }

    private void drawCsgoBox(double x1, double y1, double x2, double y2, Color color) {
        double w = x2 - x1;
        double h = y2 - y1;
        if (w <= 0 || h <= 0) return;

        double t = csgoThickness.get();
        boolean outline = csgoOutline.get();

        if (csgoStyle.get() == CsgoStyle.Full) {
            if (outline) {
                Renderer2D.COLOR.quad(x1 - 1, y1 - 1, w + 2, t + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x1 - 1, y2 - t - 1, w + 2, t + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x1 - 1, y1 - 1, t + 2, h + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x2 - t - 1, y1 - 1, t + 2, h + 2, CSGO_OUTLINE_COLOR);
            }
            Renderer2D.COLOR.quad(x1, y1, w, t, color);
            Renderer2D.COLOR.quad(x1, y2 - t, w, t, color);
            Renderer2D.COLOR.quad(x1, y1, t, h, color);
            Renderer2D.COLOR.quad(x2 - t, y1, t, h, color);
        } else {
            double cw = Math.max(t * 2.0, w * 0.25);
            double ch = Math.max(t * 2.0, h * 0.25);

            if (outline) {
                // Top-left
                Renderer2D.COLOR.quad(x1 - 1, y1 - 1, cw + 2, t + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x1 - 1, y1 - 1, t + 2, ch + 2, CSGO_OUTLINE_COLOR);
                // Top-right
                Renderer2D.COLOR.quad(x2 - cw - 1, y1 - 1, cw + 2, t + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x2 - t - 1, y1 - 1, t + 2, ch + 2, CSGO_OUTLINE_COLOR);
                // Bottom-left
                Renderer2D.COLOR.quad(x1 - 1, y2 - t - 1, cw + 2, t + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x1 - 1, y2 - ch - 1, t + 2, ch + 2, CSGO_OUTLINE_COLOR);
                // Bottom-right
                Renderer2D.COLOR.quad(x2 - cw - 1, y2 - t - 1, cw + 2, t + 2, CSGO_OUTLINE_COLOR);
                Renderer2D.COLOR.quad(x2 - t - 1, y2 - ch - 1, t + 2, ch + 2, CSGO_OUTLINE_COLOR);
            }

            // Top-left
            Renderer2D.COLOR.quad(x1, y1, cw, t, color);
            Renderer2D.COLOR.quad(x1, y1, t, ch, color);
            // Top-right
            Renderer2D.COLOR.quad(x2 - cw, y1, cw, t, color);
            Renderer2D.COLOR.quad(x2 - t, y1, t, ch, color);
            // Bottom-left
            Renderer2D.COLOR.quad(x1, y2 - t, cw, t, color);
            Renderer2D.COLOR.quad(x1, y2 - ch, t, ch, color);
            // Bottom-right
            Renderer2D.COLOR.quad(x2 - cw, y2 - t, cw, t, color);
            Renderer2D.COLOR.quad(x2 - t, y2 - ch, t, ch, color);
        }
    }

    private void drawCsgoHealthBar(double x1, double y1, double y2, LivingEntity living) {
        double h = y2 - y1;
        if (h <= 2) return;

        float maxHp = Math.max(living.getMaxHealth(), 1.0f);
        float hp = Mth.clamp(living.getHealth(), 0.0f, maxHp);
        float pct = hp / maxHp;

        double barW = Math.max(2.0, csgoThickness.get());
        double barX = x1 - 3.0 - barW;

        if (csgoOutline.get()) {
            Renderer2D.COLOR.quad(barX - 1, y1 - 1, barW + 2, h + 2, CSGO_OUTLINE_COLOR);
        }

        int r = pct < 0.5f ? 255 : (int) ((1.0f - (pct - 0.5f) * 2.0f) * 255);
        int g = pct > 0.5f ? 255 : (int) ((pct * 2.0f) * 255);
        healthBarColor.set(r, g, 45, 255);

        double fillH = h * pct;
        Renderer2D.COLOR.quad(barX, y2 - fillH, barW, fillH, healthBarColor);

        float abs = living.getAbsorptionAmount();
        if (abs > 0.0f) {
            double absH = Math.min(h, h * (abs / maxHp));
            Renderer2D.COLOR.quad(barX, y2 - absH, Math.max(1.0, barW * 0.45), absH, ABSORPTION_COLOR);
        }
    }

    private void renderItemNames(Render2DEvent event) {
        TextRenderer text = itemNameCustomFont.get() ? Fonts.RENDERER : VanillaTextRenderer.INSTANCE;
        double maxDistSq = itemNameMaxDistance.get() * itemNameMaxDistance.get();
        double scale = itemNameScale.get();
        boolean bg = itemNameBackground.get();
        boolean showCount = itemNameShowCount.get();
        Color color = itemNameColor.get();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ItemEntity item)) continue;
            if (PlayerUtils.squaredDistanceToCamera(item) > maxDistSq) continue;

            ItemStack stack = item.getItem();
            if (stack.isEmpty()) continue;

            double ix = Mth.lerp(event.tickDelta, item.xOld, item.getX());
            double iy = Mth.lerp(event.tickDelta, item.yOld, item.getY()) + item.getBbHeight() + 0.35;
            double iz = Mth.lerp(event.tickDelta, item.zOld, item.getZ());

            pos.set(ix, iy, iz);
            if (!NametagUtils.to2D(pos, scale)) continue;

            String label = stack.getHoverName().getString();
            if (showCount && stack.getCount() > 1) {
                label = label + " x" + stack.getCount();
            }

            NametagUtils.begin(pos, event.graphics);

            double tw = text.getWidth(label, true);
            double th = text.getHeight(true);
            double halfW = tw * 0.5;

            if (bg) {
                Renderer2D.COLOR.begin();
                Renderer2D.COLOR.quad(-halfW - 2.0, -th - 1.5, tw + 4.0, th + 3.0, ITEM_BG_COLOR);
                Renderer2D.COLOR.render();
            }

            text.beginBig(event.graphics);
            text.render(label, -halfW, -th, color, true);
            text.end();

            NametagUtils.end(event.graphics);
        }
    }

    public boolean forceRender() {
        return isActive() && (mode.get() == Mode.Shader || mode.get() == Mode.Glow);
    }

    private boolean checkCorner(double x, double y, double z, Vector3d min, Vector3d max) {
        pos.set(x, y, z);
        if (!NametagUtils.to2D(pos, 1)) return true;

        if (pos.x < min.x) min.x = pos.x;
        if (pos.y < min.y) min.y = pos.y;
        if (pos.z < min.z) min.z = pos.z;

        if (pos.x > max.x) max.x = pos.x;
        if (pos.y > max.y) max.y = pos.y;
        if (pos.z > max.z) max.z = pos.z;

        return false;
    }

    // Utils

    public boolean drawAsTarget(Entity entity) {
        return highlightTarget.get() && mc.hitResult instanceof EntityHitResult hr && hr.getEntity() == entity;
    }

    public boolean shouldSkip(Entity entity) {
        if (drawAsTarget(entity)) return false;
        if (!entities.get().contains(entity.getType())) return true;
        if (entity == mc.player && ignoreSelf.get()) return true;
        if (entity == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) return true;
        return !EntityUtils.isInRenderDistance(entity);
    }

    public boolean shouldSkip(EntityType<?> entityType) {
        return !entities.get().contains(entityType);
    }

    public Color getColor(Entity entity) {
        Color color;
        double alpha = 1;

        if (drawAsTarget(entity)) {
            color = targetColor.get();
        } else {
            if (!entities.get().contains(entity.getType())) return null;

            alpha = getFadeAlpha(entity);
            if (alpha == 0) return null;

            color = getEntityTypeColor(entity);
        }

        return baseColor.set(color.r, color.g, color.b, (int) (color.a * alpha));
    }

    private double getFadeAlpha(Entity entity) {
        double dist = PlayerUtils.squaredDistanceToCamera(entity.getX(), entity.getY() + entity.getEyeHeight(entity.getPose()), entity.getZ());
        double fadeDist = Math.pow(fadeDistance.get(), 2);
        double alpha = 1;
        if (dist <= fadeDist * fadeDist) alpha = (float) (Math.sqrt(dist) / fadeDist);
        if (alpha <= 0.075) alpha = 0;
        return alpha;
    }

    public Color getEntityTypeColor(Entity entity) {
        if (colorMode.get() == ESPColorMode.EntityType) {
            if (entity instanceof Player player) {
                return PlayerUtils.getPlayerColor(player, playersColor.get());
            } else {
                return switch (entity.getType().getCategory()) {
                    case CREATURE -> animalsColor.get();
                    case WATER_AMBIENT, WATER_CREATURE, UNDERGROUND_WATER_CREATURE, AXOLOTLS -> waterAnimalsColor.get();
                    case MONSTER -> monstersColor.get();
                    case AMBIENT -> ambientColor.get();
                    default -> miscColor.get();
                };
            }
        }

        if (friendOverride.get() && entity instanceof Player player
            && Friends.get().isFriend(player)) {
            return Config.get().friendColor.get();
        }

        return switch (colorMode.get()) {
            case Static -> staticColor.get();
            case Rainbow -> RainbowColors.GLOBAL;
            case Health -> EntityUtils.getColorFromHealth(entity, nonLivingEntityColor.get());
            case Distance -> EntityUtils.getColorFromDistance(entity);
            default -> playersColor.get();
        };
    }

    @Override
    public String getInfoString() {
        return mode.get() + " (" + count + ")";
    }

    public boolean isShader() {
        return isActive() && mode.get() == Mode.Shader;
    }

    public boolean isGlow() {
        return isActive() && mode.get() == Mode.Glow;
    }

    private record LightMarker(int x, int y, int z, boolean alwaysSpawn) {
    }

    private record CsgoTag(double cx, double topY, String label, Color color) {
    }

    public enum ESPColorMode {
        EntityType,
        Distance,
        Health,
        Static,
        Rainbow;

        @Override
        public String toString() {
            return this == EntityType ? "Entity Type" : super.toString();
        }
    }

    public enum Mode {
        Box,
        Wireframe,
        Csgo,
        _2D,
        Shader,
        Glow;

        @Override
        public String toString() {
            return switch (this) {
                case _2D -> "2D";
                case Csgo -> "CSGO";
                default -> super.toString();
            };
        }
    }

    public enum FillPattern {
        Flat,
        Dots,
        Lines,
        Grid
    }

    public enum CsgoStyle {
        Full,
        Corners
    }

    public enum LightStyle {
        Cross,
        Quad,
        Both
    }
}
