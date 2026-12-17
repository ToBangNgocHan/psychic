/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's TargetEspModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import psychic.events.render.Render3DEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.CombatTracker;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class TargetESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Style> style = sgGeneral.add(new EnumSetting.Builder<Style>()
        .name("style")
        .description("Visual indicator style around the active combat target.")
        .defaultValue(Style.Halo)
        .build()
    );

    private final Setting<Boolean> includeCrosshair = sgGeneral.add(new BoolSetting.Builder()
        .name("include-crosshair")
        .description("Falls back to the living entity currently under your crosshair when no recent combat target exists.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Animation speed.")
        .defaultValue(2.4)
        .range(0.5, 8.0)
        .sliderRange(0.5, 5.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Double> radiusScale = sgGeneral.add(new DoubleSetting.Builder()
        .name("radius-scale")
        .description("Radius multiplier relative to target hitbox width.")
        .defaultValue(1.18)
        .range(0.6, 2.2)
        .sliderRange(0.8, 1.8)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Integer> segments = sgGeneral.add(new IntSetting.Builder()
        .name("segments")
        .description("Ring smoothness.")
        .defaultValue(40)
        .range(16, 72)
        .sliderRange(20, 64)
        .build()
    );

    private final Setting<SettingColor> primaryColor = sgGeneral.add(new ColorSetting.Builder()
        .name("primary-color")
        .description("Primary ring color.")
        .defaultValue(new SettingColor(135, 95, 255, 235))
        .build()
    );

    private final Setting<SettingColor> secondaryColor = sgGeneral.add(new ColorSetting.Builder()
        .name("secondary-color")
        .description("Secondary accent color for trails and twin rings.")
        .defaultValue(new SettingColor(80, 220, 255, 190))
        .build()
    );

    private final Color workColor = new Color();
    private double phase;

    public TargetESP() {
        super(Categories.Render, "target-esp", "Renders an animated 3D halo or twin orbit ring around your active combat target.", "target-ring");
    }

    private Entity resolveTarget() {
        Entity target = CombatTracker.getLastTarget();
        if (target != null && target.isAlive()) return target;

        if (includeCrosshair.get() && mc.hitResult instanceof EntityHitResult ehr) {
            Entity hovered = ehr.getEntity();
            if (hovered instanceof LivingEntity living && living.isAlive() && hovered != mc.player) {
                return living;
            }
        }
        return null;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;
        Entity target = resolveTarget();
        if (target == null) return;

        phase += event.frameTime * speed.get();

        double x = Mth.lerp(event.tickDelta, target.xOld, target.getX());
        double y = Mth.lerp(event.tickDelta, target.yOld, target.getY());
        double z = Mth.lerp(event.tickDelta, target.zOld, target.getZ());
        double height = target.getBbHeight();
        double radius = Math.max(0.45, target.getBbWidth() * 0.65) * radiusScale.get();
        int segs = segments.get();

        SettingColor c1 = primaryColor.get();
        SettingColor c2 = secondaryColor.get();

        switch (style.get()) {
            case Halo -> {
                // Smoothly oscillating ring with fading ribbon echo
                double wave = 0.5 + 0.5 * Math.sin(phase);
                double ringY = y + wave * height;
                double prevWave = 0.5 + 0.5 * Math.sin(phase - 0.42);
                double prevY = y + prevWave * height;

                for (int i = 0; i < segs; i++) {
                    double t0 = (double) i / segs;
                    double t1 = (double) (i + 1) / segs;
                    double a0 = t0 * Math.PI * 2.0 + phase * 0.7;
                    double a1 = t1 * Math.PI * 2.0 + phase * 0.7;

                    double blend = 0.5 + 0.5 * Math.sin(t0 * Math.PI * 2.0 + phase);
                    lerpColor(workColor, c1, c2, blend, c1.a);

                    double x0 = x + Math.cos(a0) * radius;
                    double z0 = z + Math.sin(a0) * radius;
                    double x1 = x + Math.cos(a1) * radius;
                    double z1 = z + Math.sin(a1) * radius;

                    event.renderer.line(x0, ringY, z0, x1, ringY, z1, workColor);

                    // Soft vertical curtain between current and previous wave positions
                    workColor.a = (int) (c1.a * 0.28);
                    event.renderer.quadVertical(x0, prevY, z0, x1, ringY, z1, workColor);
                }
            }
            case Orbit -> {
                double midY = y + height * 0.52;
                double tilt = 0.42;
                drawTiltedRing(event, x, midY, z, radius, segs, phase, tilt, c1);
                drawTiltedRing(event, x, midY, z, radius * 1.06, segs, -phase * 1.15, -tilt, c2);
            }
            case Box -> {
                double pulse = 0.55 + 0.45 * Math.sin(phase * 1.4);
                workColor.set(c1.r, c1.g, c1.b, (int) (c1.a * pulse));
                Color fill = new Color(c2.r, c2.g, c2.b, (int) (c2.a * 0.25 * pulse));
                double halfW = target.getBbWidth() * 0.5 * radiusScale.get();
                event.renderer.box(x - halfW, y, z - halfW, x + halfW, y + height, z + halfW, fill, workColor, ShapeMode.Both, 0);
            }
        }
    }

    private void drawTiltedRing(Render3DEvent event, double cx, double cy, double cz, double r, int segs, double rot, double tilt, Color col) {
        double cosR = Math.cos(rot), sinR = Math.sin(rot);
        double cosT = Math.cos(tilt), sinT = Math.sin(tilt);

        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;

            double lx0 = Math.cos(a0) * r, lz0 = Math.sin(a0) * r;
            double ly0 = lz0 * sinT;
            double tz0 = lz0 * cosT;
            double wx0 = cx + (lx0 * cosR - tz0 * sinR);
            double wz0 = cz + (lx0 * sinR + tz0 * cosR);

            double lx1 = Math.cos(a1) * r, lz1 = Math.sin(a1) * r;
            double ly1 = lz1 * sinT;
            double tz1 = lz1 * cosT;
            double wx1 = cx + (lx1 * cosR - tz1 * sinR);
            double wz1 = cz + (lx1 * sinR + tz1 * cosR);

            event.renderer.line(wx0, cy + ly0, wz0, wx1, cy + ly1, wz1, col);
        }
    }

    private static void lerpColor(Color out, Color a, Color b, double t, int alpha) {
        out.set(
            (int) Mth.lerp(t, a.r, b.r),
            (int) Mth.lerp(t, a.g, b.g),
            (int) Mth.lerp(t, a.b, b.b),
            alpha
        );
    }

    public enum Style {
        Halo,
        Orbit,
        Box
    }
}
