/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.player.Player;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.*;

public class JumpCircles extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> selfOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("self-only")
        .description("Only spawn jump circles for yourself.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> maxRadius = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-radius")
        .description("Maximum circle expansion radius in blocks.")
        .defaultValue(1.45)
        .range(0.4, 4.0)
        .sliderRange(0.6, 2.5)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Double> durationSec = sgGeneral.add(new DoubleSetting.Builder()
        .name("duration")
        .description("Circle lifetime in seconds.")
        .defaultValue(0.85)
        .range(0.2, 3.0)
        .sliderRange(0.3, 2.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Integer> segments = sgGeneral.add(new IntSetting.Builder()
        .name("segments")
        .description("Circle smoothness (number of ring segments).")
        .defaultValue(36)
        .range(12, 72)
        .sliderRange(16, 64)
        .build()
    );

    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Primary jump circle color.")
        .defaultValue(new SettingColor(135, 95, 255, 220))
        .build()
    );

    private final List<Circle> circles = new ArrayList<>();
    private final Map<Integer, Boolean> prevOnGround = new HashMap<>();
    private final Color ringColor = new Color();

    public JumpCircles() {
        super(Categories.Render, "jump-circles", "Renders smooth expanding 3D rings when jumping.", "jump-rings");
    }

    @Override
    public void onDeactivate() {
        circles.clear();
        prevOnGround.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;

        long now = System.nanoTime();
        if (selfOnly.get()) {
            trackPlayer(mc.player, now);
        } else {
            for (Player player : mc.level.players()) {
                trackPlayer(player, now);
            }
        }

        long maxAge = (long) (durationSec.get() * 1_000_000_000.0);
        circles.removeIf(c -> (now - c.createdNanos) >= maxAge);
    }

    private void trackPlayer(Player player, long now) {
        int id = player.getId();
        boolean onGround = player.onGround();
        Boolean wasOnGround = prevOnGround.put(id, onGround);

        if (Boolean.TRUE.equals(wasOnGround) && !onGround && player.getDeltaMovement().y > 0.1) {
            circles.add(new Circle(player.getX(), player.getY() + 0.02, player.getZ(), now));
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (circles.isEmpty()) return;

        long now = System.nanoTime();
        double lifeNanos = Math.max(1e6, durationSec.get() * 1_000_000_000.0);
        double maxR = maxRadius.get();
        int segs = segments.get();
        SettingColor base = color.get();

        for (Circle circle : circles) {
            double progress = Math.clamp((now - circle.createdNanos) / lifeNanos, 0.0, 1.0);
            // Smooth ease-out expansion
            double eased = 1.0 - Math.pow(1.0 - progress, 3.0);
            double radius = 0.2 + maxR * eased;
            double innerRadius = Math.max(0.05, radius - 0.14 * (1.0 - progress * 0.5));
            int alpha = (int) Math.clamp(base.a * (1.0 - progress), 0, 255);
            if (alpha <= 1) continue;

            ringColor.set(base.r, base.g, base.b, alpha);

            for (int i = 0; i < segs; i++) {
                double a0 = (Math.PI * 2.0 * i) / segs;
                double a1 = (Math.PI * 2.0 * (i + 1)) / segs;

                double cos0 = Math.cos(a0), sin0 = Math.sin(a0);
                double cos1 = Math.cos(a1), sin1 = Math.sin(a1);

                event.renderer.line(
                    circle.x + cos0 * radius, circle.y, circle.z + sin0 * radius,
                    circle.x + cos1 * radius, circle.y, circle.z + sin1 * radius,
                    ringColor
                );

                // Subtle inner echo ring
                ringColor.a = alpha / 2;
                event.renderer.line(
                    circle.x + cos0 * innerRadius, circle.y, circle.z + sin0 * innerRadius,
                    circle.x + cos1 * innerRadius, circle.y, circle.z + sin1 * innerRadius,
                    ringColor
                );
                ringColor.a = alpha;
            }
        }
    }

    private record Circle(double x, double y, double z, long createdNanos) {
    }
}
