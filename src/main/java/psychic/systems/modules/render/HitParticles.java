/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's HitParticles.
 */

package psychic.systems.modules.render;

import it.unimi.dsi.fastutil.ints.Int2FloatMap;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3d;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class HitParticles extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Whether to render floating damage/heal numbers, 3D sparks, or both.")
        .defaultValue(Mode.Both)
        .build()
    );

    private final Setting<Boolean> onlyPlayers = sgGeneral.add(new BoolSetting.Builder()
        .name("only-players")
        .description("Only spawns hit particles for players.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> sparkCount = sgGeneral.add(new IntSetting.Builder()
        .name("spark-count")
        .description("Number of 3D spark cubes spawned per hit.")
        .defaultValue(8)
        .range(1, 24)
        .sliderRange(2, 16)
        .visible(() -> mode.get() != Mode.DamageText)
        .build()
    );

    private final Setting<Double> lifeTime = sgGeneral.add(new DoubleSetting.Builder()
        .name("lifetime")
        .description("Particle lifetime in seconds.")
        .defaultValue(1.4)
        .min(0.4)
        .sliderRange(0.5, 4.0)
        .build()
    );

    private final Setting<SettingColor> damageColor = sgGeneral.add(new ColorSetting.Builder()
        .name("damage-color")
        .description("Color for damage numbers and hit sparks.")
        .defaultValue(new SettingColor(255, 85, 85, 255))
        .build()
    );

    private final Setting<SettingColor> healColor = sgGeneral.add(new ColorSetting.Builder()
        .name("heal-color")
        .description("Color for healing numbers.")
        .defaultValue(new SettingColor(80, 240, 120, 255))
        .build()
    );

    private final Int2FloatMap lastHealthMap = new Int2FloatOpenHashMap();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<DamageNumber> numbers = new ArrayList<>();
    private final Vector3d pos = new Vector3d();
    private final Color tempColor = new Color();

    public HitParticles() {
        super(Categories.Render, "hit-particles", "Renders floating 3D damage/heal numbers and spark particles on entity hits.");
    }

    @Override
    public void onActivate() {
        lastHealthMap.clear();
        sparks.clear();
        numbers.clear();
    }

    @Override
    public void onDeactivate() {
        lastHealthMap.clear();
        sparks.clear();
        numbers.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        long maxAge = (long) (lifeTime.get() * 1000.0);

        sparks.removeIf(s -> now - s.spawnTime > maxAge);
        numbers.removeIf(n -> now - n.spawnTime > maxAge);

        for (Spark s : sparks) {
            s.x += s.vx;
            s.y += s.vy;
            s.z += s.vz;
            s.vy -= 0.012;
            s.vx *= 0.96;
            s.vz *= 0.96;
        }

        for (DamageNumber n : numbers) {
            n.y += 0.025;
        }

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (onlyPlayers.get() && !(entity instanceof Player)) continue;
            if (mc.player.distanceToSqr(entity) > 40 * 40) continue;

            float hp = living.getHealth() + living.getAbsorptionAmount();
            int id = entity.getId();
            if (!lastHealthMap.containsKey(id)) {
                lastHealthMap.put(id, hp);
                continue;
            }

            float prev = lastHealthMap.get(id);
            float diff = hp - prev;
            if (Math.abs(diff) >= 0.25f) {
                lastHealthMap.put(id, hp);
                double ex = living.getX();
                double ey = living.getY() + living.getBbHeight() * 0.65;
                double ez = living.getZ();

                if (mode.get() != Mode.Sparks) {
                    String text = diff < 0
                        ? String.format("-%.1f", -diff)
                        : String.format("+%.1f", diff);
                    numbers.add(new DamageNumber(
                        ex + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.4,
                        ey,
                        ez + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.4,
                        text,
                        diff > 0,
                        now
                    ));
                }

                if (diff < 0 && mode.get() != Mode.DamageText) {
                    int count = sparkCount.get();
                    for (int i = 0; i < count; i++) {
                        sparks.add(new Spark(
                            ex,
                            ey,
                            ez,
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.22,
                            ThreadLocalRandom.current().nextDouble() * 0.16 + 0.04,
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.22,
                            now
                        ));
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (sparks.isEmpty()) return;

        long now = System.currentTimeMillis();
        double maxAge = lifeTime.get() * 1000.0;
        SettingColor base = damageColor.get();

        for (Spark s : sparks) {
            double alpha = Math.max(0.0, 1.0 - (now - s.spawnTime) / maxAge);
            tempColor.set(base.r, base.g, base.b, (int) (base.a * alpha));
            double r = 0.045 * (0.4 + 0.6 * alpha);
            event.renderer.box(s.x - r, s.y - r, s.z - r, s.x + r, s.y + r, s.z + r, tempColor, tempColor, ShapeMode.Both, 0);
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (numbers.isEmpty()) return;

        long now = System.currentTimeMillis();
        double maxAge = lifeTime.get() * 1000.0;
        TextRenderer text = TextRenderer.get();

        for (DamageNumber n : numbers) {
            pos.set(n.x, n.y, n.z);
            if (!NametagUtils.to2D(pos, 1.0)) continue;

            double alpha = Math.max(0.0, 1.0 - (now - n.spawnTime) / maxAge);
            SettingColor base = n.isHeal ? healColor.get() : damageColor.get();
            tempColor.set(base.r, base.g, base.b, (int) (base.a * alpha));

            NametagUtils.begin(pos, event.graphics);
            text.beginBig(event.graphics);

            double w = text.getWidth(n.text);
            double h = text.getHeight();
            text.render(n.text, -w / 2.0, -h / 2.0, tempColor, true);

            text.end();
            NametagUtils.end();
        }
    }

    public enum Mode {
        DamageText,
        Sparks,
        Both
    }

    private static class Spark {
        double x, y, z, vx, vy, vz;
        final long spawnTime;

        Spark(double x, double y, double z, double vx, double vy, double vz, long spawnTime) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.spawnTime = spawnTime;
        }
    }

    private static class DamageNumber {
        double x, y, z;
        final String text;
        final boolean isHeal;
        final long spawnTime;

        DamageNumber(double x, double y, double z, String text, boolean isHeal, long spawnTime) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.text = text;
            this.isHeal = isHeal;
            this.spawnTime = spawnTime;
        }
    }
}
