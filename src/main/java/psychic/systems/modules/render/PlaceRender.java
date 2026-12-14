/*
 * This file is part of the Psychic client.
 * Inspired by LeavesHack's PlaceRender.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import psychic.events.entity.player.PlaceBlockEvent;
import psychic.events.game.GameLeftEvent;
import psychic.events.render.Render3DEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PlaceRender extends Module {
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How placed block animations are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<AnimationMode> animationMode = sgRender.add(new EnumSetting.Builder<AnimationMode>()
        .name("animation")
        .description("Visual animation style for placed blocks.")
        .defaultValue(AnimationMode.ShrinkAndFade)
        .build()
    );

    private final Setting<Integer> durationMs = sgRender.add(new IntSetting.Builder()
        .name("duration-ms")
        .description("Fade duration in milliseconds.")
        .defaultValue(450)
        .min(100)
        .sliderRange(100, 1500)
        .build()
    );

    private final Setting<Double> curveExponent = sgRender.add(new DoubleSetting.Builder()
        .name("curve")
        .description("Easing curve exponent for the animation.")
        .defaultValue(2.5)
        .min(0.5)
        .sliderRange(0.5, 6.0)
        .build()
    );

    private final Setting<SettingColor> sideStartColor = sgRender.add(new ColorSetting.Builder()
        .name("side-start")
        .description("Initial fill color when a block is placed.")
        .defaultValue(new SettingColor(140, 130, 255, 75))
        .build()
    );

    private final Setting<SettingColor> sideEndColor = sgRender.add(new ColorSetting.Builder()
        .name("side-end")
        .description("Final fill color as the animation finishes.")
        .defaultValue(new SettingColor(140, 130, 255, 0))
        .build()
    );

    private final Setting<SettingColor> lineStartColor = sgRender.add(new ColorSetting.Builder()
        .name("line-start")
        .description("Initial outline color when a block is placed.")
        .defaultValue(new SettingColor(160, 145, 255, 240))
        .build()
    );

    private final Setting<SettingColor> lineEndColor = sgRender.add(new ColorSetting.Builder()
        .name("line-end")
        .description("Final outline color as the animation finishes.")
        .defaultValue(new SettingColor(160, 145, 255, 0))
        .build()
    );

    private final Map<BlockPos, Long> placedBlocks = new ConcurrentHashMap<>();
    private final Color tempSide = new Color();
    private final Color tempLine = new Color();

    public PlaceRender() {
        super(Categories.Render, "place-render", "Renders smooth fading and shrinking 3D animations whenever you place blocks.");
    }

    public void addBlock(BlockPos pos) {
        if (isActive() && pos != null) {
            placedBlocks.put(pos.immutable(), System.currentTimeMillis());
        }
    }

    @Override
    public void onDeactivate() {
        placedBlocks.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        placedBlocks.clear();
    }

    @EventHandler
    private void onPlaceBlock(PlaceBlockEvent event) {
        if (event.blockPos != null) {
            placedBlocks.put(event.blockPos.immutable(), System.currentTimeMillis());
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (placedBlocks.isEmpty()) return;

        long now = System.currentTimeMillis();
        long dur = Math.max(50L, durationMs.get());
        double exp = curveExponent.get();

        Iterator<Map.Entry<BlockPos, Long>> it = placedBlocks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            long elapsed = now - entry.getValue();
            if (elapsed >= dur) {
                it.remove();
                continue;
            }

            double t = Mth.clamp((double) elapsed / (double) dur, 0.0, 1.0);
            double eased = Math.pow(t, exp);
            double remain = 1.0 - eased;

            BlockPos pos = entry.getKey();
            double half = animationMode.get() == AnimationMode.Fade ? 0.5 : Math.max(0.04, 0.5 * remain);
            double cx = pos.getX() + 0.5;
            double cy = pos.getY() + 0.5;
            double cz = pos.getZ() + 0.5;

            AABB box = new AABB(cx - half, cy - half, cz - half, cx + half, cy + half, cz + half);
            lerpColor(tempSide, sideStartColor.get(), sideEndColor.get(), eased);
            lerpColor(tempLine, lineStartColor.get(), lineEndColor.get(), eased);

            event.renderer.box(box, tempSide, tempLine, shapeMode.get(), 0);
        }
    }

    private void lerpColor(Color out, Color start, Color end, double t) {
        out.set(
            (int) Math.round(start.r + (end.r - start.r) * t),
            (int) Math.round(start.g + (end.g - start.g) * t),
            (int) Math.round(start.b + (end.b - start.b) * t),
            (int) Math.round(start.a + (end.a - start.a) * t)
        );
    }

    public enum AnimationMode {
        ShrinkAndFade,
        Fade
    }
}
