/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's HitParticlesModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.render.Render3DEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class HitParticles extends Module {
    private static final int MAX_PARTICLES = 250;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Shape> shape = sgGeneral.add(new EnumSetting.Builder<Shape>()
        .name("shape")
        .description("3D particle geometry.")
        .defaultValue(Shape.Spark)
        .build()
    );

    private final Setting<Integer> count = sgGeneral.add(new IntSetting.Builder()
        .name("count")
        .description("Number of particles spawned per hit.")
        .defaultValue(14)
        .range(2, 48)
        .sliderRange(4, 32)
        .build()
    );

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Initial outward burst velocity.")
        .defaultValue(2.6)
        .range(0.5, 8.0)
        .sliderRange(1.0, 5.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Double> size = sgGeneral.add(new DoubleSetting.Builder()
        .name("size")
        .description("Particle size in blocks.")
        .defaultValue(0.08)
        .range(0.02, 0.25)
        .sliderRange(0.03, 0.16)
        .decimalPlaces(3)
        .build()
    );

    private final Setting<Double> lifetimeSec = sgGeneral.add(new DoubleSetting.Builder()
        .name("lifetime")
        .description("Particle duration in seconds.")
        .defaultValue(0.75)
        .range(0.2, 2.5)
        .sliderRange(0.3, 1.5)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Double> gravity = sgGeneral.add(new DoubleSetting.Builder()
        .name("gravity")
        .description("Downward acceleration applied to particles.")
        .defaultValue(5.5)
        .range(0.0, 15.0)
        .sliderRange(0.0, 10.0)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Particle color.")
        .defaultValue(new SettingColor(255, 195, 70, 240))
        .build()
    );

    private final List<Particle> particles = new ArrayList<>();
    private final BlockPos.MutableBlockPos probePos = new BlockPos.MutableBlockPos();
    private final Color drawColor = new Color();
    private final Color fillColor = new Color();

    public HitParticles() {
        super(Categories.Render, "hit-particles", "Spawns crisp 3D physics sparks and cubes when hitting entities.", "hit-sparks");
    }

    @Override
    public void onDeactivate() {
        particles.clear();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (mc.level == null) return;
        Entity target = event.entity;
        if (!(target instanceof LivingEntity)) return;

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double cx = target.getX();
        double cy = target.getY() + target.getBbHeight() * 0.55;
        double cz = target.getZ();
        double spd = speed.get();
        double life = lifetimeSec.get();
        int spawn = count.get();

        for (int i = 0; i < spawn; i++) {
            if (particles.size() >= MAX_PARTICLES) particles.removeFirst();

            double theta = rng.nextDouble(0.0, Math.PI * 2.0);
            double phi = rng.nextDouble(-0.4, Math.PI * 0.45);
            double v = spd * rng.nextDouble(0.45, 1.15);

            double vx = Math.cos(theta) * Math.cos(phi) * v;
            double vy = Math.sin(phi) * v + rng.nextDouble(0.4, 1.4);
            double vz = Math.sin(theta) * Math.cos(phi) * v;

            particles.add(new Particle(cx, cy, cz, vx, vy, vz, life));
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (particles.isEmpty() || mc.level == null) return;

        double dt = Math.min(event.frameTime, 0.05);
        double grav = gravity.get();
        double s = size.get();
        SettingColor base = color.get();
        Shape mode = shape.get();

        for (Iterator<Particle> it = particles.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            p.age += dt;
            if (p.age >= p.maxAge) {
                it.remove();
                continue;
            }

            p.vy -= grav * dt;
            double nx = p.x + p.vx * dt;
            double ny = p.y + p.vy * dt;
            double nz = p.z + p.vz * dt;

            // Simple ground/wall bounce
            probePos.set(Math.floor(nx), Math.floor(ny), Math.floor(nz));
            if (!mc.level.getBlockState(probePos).isAir()) {
                p.vy = -p.vy * 0.45;
                p.vx *= 0.72;
                p.vz *= 0.72;
            } else {
                p.x = nx;
                p.y = ny;
                p.z = nz;
            }

            p.vx *= Math.pow(0.82, dt * 20.0);
            p.vz *= Math.pow(0.82, dt * 20.0);

            double remain = 1.0 - (p.age / p.maxAge);
            int alpha = (int) Math.clamp(base.a * remain, 0, 255);
            if (alpha <= 2) continue;

            drawColor.set(base.r, base.g, base.b, alpha);
            double half = s * (0.45 + 0.55 * remain);

            switch (mode) {
                case Spark -> {
                    event.renderer.line(p.x - half, p.y, p.z, p.x + half, p.y, p.z, drawColor);
                    event.renderer.line(p.x, p.y - half, p.z, p.x, p.y + half, p.z, drawColor);
                    event.renderer.line(p.x, p.y, p.z - half, p.x, p.y, p.z + half, drawColor);
                }
                case Cube -> {
                    fillColor.set(base.r, base.g, base.b, alpha / 2);
                    event.renderer.box(p.x - half, p.y - half, p.z - half, p.x + half, p.y + half, p.z + half, fillColor, drawColor, ShapeMode.Both, 0);
                }
                case Streak -> {
                    double tail = 0.06;
                    event.renderer.line(p.x, p.y, p.z, p.x - p.vx * tail, p.y - p.vy * tail, p.z - p.vz * tail, drawColor);
                }
            }
        }
    }

    private static final class Particle {
        double x, y, z;
        double vx, vy, vz;
        double age;
        final double maxAge;

        Particle(double x, double y, double z, double vx, double vy, double vz, double maxAge) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.maxAge = maxAge;
        }
    }

    public enum Shape {
        Spark,
        Cube,
        Streak
    }
}
