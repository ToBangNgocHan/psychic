/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's RangeCircle module.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import psychic.events.render.Render3DEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class RangeCircle extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> radius = sgGeneral.add(new DoubleSetting.Builder()
        .name("radius")
        .description("Radius of your combat reach circle in blocks.")
        .defaultValue(3.0)
        .range(1.0, 6.5)
        .sliderRange(2.0, 5.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Integer> segments = sgGeneral.add(new IntSetting.Builder()
        .name("segments")
        .description("Circle smoothness.")
        .defaultValue(48)
        .range(16, 96)
        .sliderRange(24, 72)
        .build()
    );

    private final Setting<Boolean> showOthers = sgGeneral.add(new BoolSetting.Builder()
        .name("other-players")
        .description("Also renders reach circles around nearby enemy players.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> otherRadius = sgGeneral.add(new DoubleSetting.Builder()
        .name("other-radius")
        .description("Reach radius shown around other players.")
        .defaultValue(3.0)
        .range(1.0, 6.5)
        .sliderRange(2.0, 4.5)
        .decimalPlaces(2)
        .visible(showOthers::get)
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Skips friends when rendering other players' reach rings.")
        .defaultValue(true)
        .visible(showOthers::get)
        .build()
    );

    private final Setting<Boolean> pulse = sgGeneral.add(new BoolSetting.Builder()
        .name("pulse")
        .description("Subtly pulses alpha over time.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> selfColor = sgGeneral.add(new ColorSetting.Builder()
        .name("self-color")
        .description("Color of your own reach ring.")
        .defaultValue(new SettingColor(125, 195, 255, 200))
        .build()
    );

    private final Setting<SettingColor> otherColor = sgGeneral.add(new ColorSetting.Builder()
        .name("other-color")
        .description("Color of nearby players' reach rings.")
        .defaultValue(new SettingColor(255, 85, 95, 175))
        .visible(showOthers::get)
        .build()
    );

    private final Color workColor = new Color();

    public RangeCircle() {
        super(Categories.Render, "range-circle", "Draws a clean 3D combat reach ring at your feet and optionally around opponents.", "reach-ring");
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) return;

        double alphaFactor = pulse.get() ? (0.72 + 0.28 * Math.sin(System.currentTimeMillis() / 320.0)) : 1.0;
        int segs = segments.get();

        SettingColor sc = selfColor.get();
        workColor.set(sc.r, sc.g, sc.b, (int) Math.clamp(sc.a * alphaFactor, 0, 255));
        drawRing(event, mc.player, radius.get(), segs, workColor);

        if (showOthers.get()) {
            SettingColor oc = otherColor.get();
            workColor.set(oc.r, oc.g, oc.b, (int) Math.clamp(oc.a * alphaFactor, 0, 255));
            double r = otherRadius.get();
            for (Player player : mc.level.players()) {
                if (player == mc.player || !player.isAlive() || player.isSpectator()) continue;
                if (ignoreFriends.get() && Friends.get().isFriend(player)) continue;
                if (mc.player.distanceToSqr(player) > 1024.0) continue;
                drawRing(event, player, r, segs, workColor);
            }
        }
    }

    private void drawRing(Render3DEvent event, Player player, double r, int segs, Color color) {
        double cx = Mth.lerp(event.tickDelta, player.xOld, player.getX());
        double cy = Mth.lerp(event.tickDelta, player.yOld, player.getY()) + 0.04;
        double cz = Mth.lerp(event.tickDelta, player.zOld, player.getZ());

        double step = (Math.PI * 2.0) / segs;
        for (int i = 0; i < segs; i++) {
            double a0 = i * step;
            double a1 = (i + 1) * step;
            event.renderer.line(
                cx + Math.cos(a0) * r, cy, cz + Math.sin(a0) * r,
                cx + Math.cos(a1) * r, cy, cz + Math.sin(a1) * r,
                color
            );
        }
    }
}
