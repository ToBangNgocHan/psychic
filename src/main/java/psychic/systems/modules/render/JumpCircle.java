/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's JumpCircle.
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

public class JumpCircle extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> onlySelf = sgGeneral.add(new BoolSetting.Builder()
        .name("only-self")
        .description("Only spawns jump circles for yourself.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> maxRadius = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-radius")
        .description("Maximum expansion radius of the jump circle.")
        .defaultValue(1.5)
        .min(0.3)
        .sliderRange(0.5, 4.0)
        .build()
    );

    private final Setting<Double> durationSeconds = sgGeneral.add(new DoubleSetting.Builder()
        .name("duration")
        .description("How long each jump circle lasts in seconds.")
        .defaultValue(1.8)
        .min(0.3)
        .sliderRange(0.5, 5.0)
        .build()
    );

    private final Setting<Integer> rings = sgGeneral.add(new IntSetting.Builder()
        .name("rings")
        .description("Number of concentric rings per jump circle.")
        .defaultValue(2)
        .range(1, 4)
        .sliderRange(1, 4)
        .build()
    );

    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Color of the jump circle.")
        .defaultValue(new SettingColor(135, 115, 255, 220))
        .build()
    );

    private final List<Circle> circles = new ArrayList<>();
    private final Map<UUID, Boolean> wasOnGround = new HashMap<>();
    private final Color renderColor = new Color();

    public JumpCircle() {
        super(Categories.Render, "jump-circle", "Renders an expanding animated 3D ring when players jump.");
    }

    @Override
    public void onActivate() {
        circles.clear();
        wasOnGround.clear();
    }

    @Override
    public void onDeactivate() {
        circles.clear();
        wasOnGround.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        long maxAge = (long) (durationSeconds.get() * 1000.0);
        circles.removeIf(c -> now - c.spawnTime > maxAge);

        for (Player player : mc.level.players()) {
            if (onlySelf.get() && player != mc.player) continue;

            UUID id = player.getUUID();
            boolean prevGround = wasOnGround.getOrDefault(id, player.onGround());
            boolean currGround = player.onGround();

            if (prevGround && !currGround && player.getDeltaMovement().y > 0.05) {
                circles.add(new Circle(player.getX(), Math.floor(player.getY()) + 0.02, player.getZ(), now));
            }
            wasOnGround.put(id, currGround);
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (circles.isEmpty()) return;

        long now = System.currentTimeMillis();
        double maxAge = durationSeconds.get() * 1000.0;
        SettingColor base = color.get();
        int segments = 48;
        int ringCount = rings.get();

        for (Circle circle : circles) {
            double progress = Math.min(1.0, (now - circle.spawnTime) / maxAge);
            // Ease-out cubic expansion
            double eased = 1.0 - Math.pow(1.0 - progress, 3.0);
            double alphaFactor = 1.0 - progress;

            for (int rIdx = 0; rIdx < ringCount; rIdx++) {
                double ringScale = 1.0 - (rIdx * 0.2);
                double radius = maxRadius.get() * eased * ringScale;
                if (radius <= 0.02) continue;

                renderColor.set(base.r, base.g, base.b, (int) (base.a * alphaFactor * (1.0 - rIdx * 0.25)));

                int prev = -1;
                int first = -1;
                for (int i = 0; i < segments; i++) {
                    double angle = (2.0 * Math.PI * i) / segments;
                    double x = circle.x + Math.cos(angle) * radius;
                    double z = circle.z + Math.sin(angle) * radius;
                    event.renderer.lines.ensureLineCapacity();
                    int idx = event.renderer.lines.vec3(x, circle.y, z).color(renderColor).next();
                    if (first == -1) first = idx;
                    if (prev != -1) event.renderer.lines.line(prev, idx);
                    prev = idx;
                }
                if (prev != -1 && first != -1) {
                    event.renderer.lines.line(prev, first);
                }
            }
        }
    }

    private record Circle(double x, double y, double z, long spawnTime) {
    }
}
