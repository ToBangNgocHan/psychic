/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' RadarHud, upgraded with yaw-rotation, crosshairs, and friend coloring.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.systems.modules.Modules;
import psychic.systems.modules.combat.AntiBot;
import psychic.systems.modules.render.ESP;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.Set;

import static psychic.Psychic.mc;

public class RadarHud extends HudElement {
    public static final HudElementInfo<RadarHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "radar",
        "Draws a yaw-rotated 2D minimap radar showing nearby entities and friends.",
        RadarHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Set<EntityType<?>>> entities = sgGeneral.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Entity types displayed on the radar.")
        .defaultValue(EntityTypes.PLAYER)
        .build()
    );

    private final Setting<Double> size = sgGeneral.add(new DoubleSetting.Builder()
        .name("size")
        .description("Width and height of the radar in pixels.")
        .defaultValue(120.0)
        .min(60.0)
        .sliderRange(60.0, 240.0)
        .onChanged(_ -> updateSize())
        .build()
    );

    private final Setting<Double> zoom = sgGeneral.add(new DoubleSetting.Builder()
        .name("zoom")
        .description("Pixels per block on the radar.")
        .defaultValue(1.5)
        .min(0.25)
        .sliderRange(0.25, 4.0)
        .build()
    );

    private final Setting<Boolean> rotateWithPlayer = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates the radar so up always matches your facing direction.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> letters = sgGeneral.add(new BoolSetting.Builder()
        .name("letters")
        .description("Renders the first letter of each entity type instead of dots.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background")
        .description("Radar background fill color.")
        .defaultValue(new SettingColor(14, 16, 22, 185))
        .build()
    );

    private final Setting<SettingColor> borderColor = sgColors.add(new ColorSetting.Builder()
        .name("border")
        .description("Radar border and crosshair color.")
        .defaultValue(new SettingColor(120, 100, 255, 160))
        .build()
    );

    private final Setting<SettingColor> playerColor = sgColors.add(new ColorSetting.Builder()
        .name("player-color")
        .description("Dot color for non-friend players.")
        .defaultValue(new SettingColor(255, 80, 90, 255))
        .build()
    );

    private final Setting<SettingColor> friendColor = sgColors.add(new ColorSetting.Builder()
        .name("friend-color")
        .description("Dot color for friends.")
        .defaultValue(new SettingColor(75, 235, 130, 255))
        .build()
    );

    private final Setting<SettingColor> selfColor = sgColors.add(new ColorSetting.Builder()
        .name("self-color")
        .description("Center marker color for yourself.")
        .defaultValue(new SettingColor(255, 255, 255, 255))
        .build()
    );

    private final Color crosshairColor = new Color();

    public RadarHud() {
        super(INFO);
        updateSize();
    }

    private void updateSize() {
        double s = size.get();
        setSize(s, s);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = size.get();
        setSize(s, s);

        double cx = x + s / 2.0;
        double cy = y + s / 2.0;

        // Background and border
        renderer.quad(x, y, s, s, backgroundColor.get());
        Color border = borderColor.get();
        renderer.quad(x, y, s, 1, border);
        renderer.quad(x, y + s - 1, s, 1, border);
        renderer.quad(x, y, 1, s, border);
        renderer.quad(x + s - 1, y, 1, s, border);

        // Subtle crosshairs
        crosshairColor.set(border.r, border.g, border.b, Math.max(20, border.a / 3));
        renderer.quad(cx - 0.5, y + 1, 1, s - 2, crosshairColor);
        renderer.quad(x + 1, cy - 0.5, s - 2, 1, crosshairColor);

        // Center self marker
        renderer.quad(cx - 2, cy - 2, 4, 4, selfColor.get());

        if (mc.player == null || mc.level == null) return;

        ESP esp = Modules.get().get(ESP.class);
        double z = zoom.get();
        double half = s / 2.0 - 4.0;
        double yawRad = rotateWithPlayer.get() ? Math.toRadians(mc.player.getYRot() + 180.0) : 0.0;
        double cos = Math.cos(yawRad);
        double sin = Math.sin(yawRad);

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == mc.player || !entity.isAlive()) continue;
            if (!entities.get().contains(entity.getType())) continue;
            if (entity instanceof Player p && AntiBot.isBot(p)) continue;

            double dx = (entity.getX() - mc.player.getX()) * z;
            double dz = (entity.getZ() - mc.player.getZ()) * z;

            double rx = rotateWithPlayer.get() ? (dx * cos + dz * sin) : dx;
            double ry = rotateWithPlayer.get() ? (-dx * sin + dz * cos) : dz;

            if (Math.abs(rx) > half || Math.abs(ry) > half) continue;

            Color c;
            if (entity instanceof Player p) {
                c = Friends.get().isFriend(p) ? friendColor.get() : playerColor.get();
            } else {
                c = esp != null ? esp.getColor(entity) : null;
                if (c == null) c = Color.WHITE;
            }

            if (letters.get()) {
                String ch = entity.getType().toShortString();
                String icon = ch.isEmpty() ? "*" : ch.substring(0, 1).toUpperCase();
                renderer.text(icon, cx + rx - 3, cy + ry - 4, c, true, 0.85);
            } else {
                renderer.quad(cx + rx - 2, cy + ry - 2, 4, 4, c);
            }
        }
    }
}
