/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's RadarModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import psychic.settings.*;
import psychic.systems.config.Config;
import psychic.systems.friends.Friends;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import static psychic.Psychic.mc;

public class RadarHud extends HudElement {
    public static final HudElementInfo<RadarHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "radar",
        "Compact 2D rotating entity radar showing players, friends, and mobs.",
        RadarHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Integer> size = sgGeneral.add(new IntSetting.Builder()
        .name("size")
        .description("Radar width and height in pixels.")
        .defaultValue(108)
        .range(60, 220)
        .sliderRange(72, 180)
        .onChanged(_ -> updateSize())
        .build()
    );

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Detection range in blocks from center to radar edge.")
        .defaultValue(64.0)
        .range(16.0, 256.0)
        .sliderRange(24.0, 128.0)
        .build()
    );

    private final Setting<Boolean> rotateWithPlayer = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates the radar to match your camera yaw.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showPlayers = sgGeneral.add(new BoolSetting.Builder()
        .name("players")
        .description("Displays other players on the radar.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showHostiles = sgGeneral.add(new BoolSetting.Builder()
        .name("hostiles")
        .description("Displays hostile mobs on the radar.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showPassives = sgGeneral.add(new BoolSetting.Builder()
        .name("passives")
        .description("Displays passive/neutral animals on the radar.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background")
        .description("Radar panel background color.")
        .defaultValue(new SettingColor(12, 14, 22, 185))
        .build()
    );

    private final Setting<SettingColor> borderColor = sgColors.add(new ColorSetting.Builder()
        .name("border")
        .description("Radar border & crosshair color.")
        .defaultValue(new SettingColor(135, 95, 255, 190))
        .build()
    );

    private final Setting<SettingColor> playerColor = sgColors.add(new ColorSetting.Builder()
        .name("player-color")
        .description("Dot color for non-friend players.")
        .defaultValue(new SettingColor(255, 75, 85, 255))
        .build()
    );

    private final Setting<SettingColor> hostileColor = sgColors.add(new ColorSetting.Builder()
        .name("hostile-color")
        .description("Dot color for hostile mobs.")
        .defaultValue(new SettingColor(255, 165, 55, 230))
        .build()
    );

    private final Setting<SettingColor> passiveColor = sgColors.add(new ColorSetting.Builder()
        .name("passive-color")
        .description("Dot color for passive mobs.")
        .defaultValue(new SettingColor(95, 220, 120, 210))
        .build()
    );

    private final Color gridColor = new Color(255, 255, 255, 32);

    public RadarHud() {
        super(INFO);
        updateSize();
    }

    private void updateSize() {
        double s = size.get();
        setSize(s, s);
    }

    @Override
    public void tick(HudRenderer renderer) {
        updateSize();
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = size.get();
        double half = s / 2.0;
        double cx = this.x + half;
        double cy = this.y + half;

        // Background + Border
        renderer.quad(this.x, this.y, s, s, backgroundColor.get());
        Color border = borderColor.get();
        renderer.line(this.x, this.y, this.x + s, this.y, border);
        renderer.line(this.x + s, this.y, this.x + s, this.y + s, border);
        renderer.line(this.x + s, this.y + s, this.x, this.y + s, border);
        renderer.line(this.x, this.y + s, this.x, this.y, border);

        // Crosshair axes
        renderer.line(cx, this.y + 2, cx, this.y + s - 2, gridColor);
        renderer.line(this.x + 2, cy, this.x + s - 2, cy, gridColor);

        if (mc.player != null && mc.level != null) {
            double maxRange = range.get();
            double scaleFactor = (half - 5.0) / maxRange;
            double yawRad = rotateWithPlayer.get() ? Math.toRadians(mc.player.getYRot() + 180.0) : 0.0;
            double cos = Math.cos(yawRad);
            double sin = Math.sin(yawRad);

            // North compass marker on radar perimeter
            double northDx = 0.0;
            double northDz = -1.0;
            double nrX = northDx * cos - northDz * sin;
            double nrY = northDx * sin + northDz * cos;
            double nScale = (half - 7.0) / Math.max(Math.abs(nrX), Math.abs(nrY));
            double nx = cx + nrX * Math.min(half - 7.0, nScale);
            double ny = cy + nrY * Math.min(half - 7.0, nScale);
            renderer.text("N", nx - 2.5, ny - 4.0, border, true, 0.72);

            double px = mc.player.getX();
            double pz = mc.player.getZ();

            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity == mc.player) continue;

                Color dotColor = resolveEntityColor(entity);
                if (dotColor == null) continue;

                double dx = entity.getX() - px;
                double dz = entity.getZ() - pz;
                if (dx * dx + dz * dz > maxRange * maxRange) continue;

                double rx = (dx * cos - dz * sin) * scaleFactor;
                double ry = (dx * sin + dz * cos) * scaleFactor;

                double dotX = Math.clamp(cx + rx, this.x + 3, this.x + s - 3);
                double dotY = Math.clamp(cy + ry, this.y + 3, this.y + s - 3);
                double dotSize = entity instanceof Player ? 3.5 : 2.5;

                renderer.quad(dotX - dotSize / 2.0, dotY - dotSize / 2.0, dotSize, dotSize, dotColor);
            }
        }

        // Self center marker
        renderer.quad(cx - 2.0, cy - 2.0, 4.0, 4.0, Color.WHITE);
    }

    private Color resolveEntityColor(Entity entity) {
        if (entity instanceof Player player) {
            if (!showPlayers.get()) return null;
            if (Friends.get().isFriend(player)) {
                return Config.get().friendColor.get();
            }
            return playerColor.get();
        }
        if (entity instanceof Monster) {
            return showHostiles.get() ? hostileColor.get() : null;
        }
        MobCategory cat = entity.getType().getCategory();
        if (cat == MobCategory.CREATURE || cat == MobCategory.AMBIENT || cat == MobCategory.WATER_CREATURE) {
            return showPassives.get() ? passiveColor.get() : null;
        }
        return null;
    }
}
