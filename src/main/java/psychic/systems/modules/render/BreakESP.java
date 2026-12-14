/*
 * This file is part of the Psychic client.
 * Inspired by LeavesHack's BreakESP.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.renderer.ShapeMode;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.BreakManager;

import java.text.DecimalFormat;

public class BreakESP extends Module {
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgText = settings.createGroup("Text");

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the break progress box is rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<Boolean> showDoubleMine = sgRender.add(new BoolSetting.Builder()
        .name("double-mine")
        .description("Also renders secondary (double-mine) break targets.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> enemySideColor = sgRender.add(new ColorSetting.Builder()
        .name("enemy-side")
        .description("Fill color for enemy mining progress.")
        .defaultValue(new SettingColor(255, 70, 95, 60))
        .build()
    );

    private final Setting<SettingColor> enemyLineColor = sgRender.add(new ColorSetting.Builder()
        .name("enemy-line")
        .description("Outline color for enemy mining progress.")
        .defaultValue(new SettingColor(255, 70, 95, 240))
        .build()
    );

    private final Setting<SettingColor> friendSideColor = sgRender.add(new ColorSetting.Builder()
        .name("friend-side")
        .description("Fill color for friend/self mining progress.")
        .defaultValue(new SettingColor(80, 230, 140, 55))
        .build()
    );

    private final Setting<SettingColor> friendLineColor = sgRender.add(new ColorSetting.Builder()
        .name("friend-line")
        .description("Outline color for friend/self mining progress.")
        .defaultValue(new SettingColor(80, 230, 140, 235))
        .build()
    );

    private final Setting<SettingColor> doubleSideColor = sgRender.add(new ColorSetting.Builder()
        .name("double-side")
        .description("Fill color for secondary double-mine targets.")
        .defaultValue(new SettingColor(145, 110, 255, 55))
        .visible(showDoubleMine::get)
        .build()
    );

    private final Setting<SettingColor> doubleLineColor = sgRender.add(new ColorSetting.Builder()
        .name("double-line")
        .description("Outline color for secondary double-mine targets.")
        .defaultValue(new SettingColor(165, 130, 255, 235))
        .visible(showDoubleMine::get)
        .build()
    );

    private final Setting<Boolean> renderText = sgText.add(new BoolSetting.Builder()
        .name("render-text")
        .description("Displays miner name and break percentage on the block.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> textScale = sgText.add(new DoubleSetting.Builder()
        .name("text-scale")
        .description("Scale of the 2D progress label.")
        .defaultValue(1.0)
        .min(0.5)
        .sliderRange(0.5, 2.5)
        .visible(renderText::get)
        .build()
    );

    private final Setting<SettingColor> nameColor = sgText.add(new ColorSetting.Builder()
        .name("name-color")
        .description("Color of the miner name label.")
        .defaultValue(new SettingColor(245, 245, 255, 255))
        .visible(renderText::get)
        .build()
    );

    private final Setting<SettingColor> percentColor = sgText.add(new ColorSetting.Builder()
        .name("percent-color")
        .description("Color of the break percentage label.")
        .defaultValue(new SettingColor(165, 145, 255, 255))
        .visible(renderText::get)
        .build()
    );

    private final DecimalFormat df = new DecimalFormat("0.0");
    private final Vector3d projected = new Vector3d();

    public BreakESP() {
        super(Categories.Render, "break-esp", "Renders animated 3D break progress boxes, miner names, and double-mine targets.");
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;

        for (BreakManager.BreakData data : BreakManager.INSTANCE.getPrimaryBreaks().values()) {
            Player player = data.getPlayer();
            if (player == null || data.failed) continue;

            boolean friendly = player == mc.player || Friends.get().isFriend(player);
            renderProgressBox(
                event, data,
                friendly ? friendSideColor.get() : enemySideColor.get(),
                friendly ? friendLineColor.get() : enemyLineColor.get()
            );
        }

        if (!showDoubleMine.get()) return;

        for (BreakManager.BreakData data : BreakManager.INSTANCE.getSecondaryBreaks().values()) {
            Player player = data.getPlayer();
            if (player == null || mc.level.getBlockState(data.pos).isAir()) continue;
            renderProgressBox(event, data, doubleSideColor.get(), doubleLineColor.get());
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!renderText.get() || mc.level == null || mc.player == null) return;

        for (BreakManager.BreakData data : BreakManager.INSTANCE.getPrimaryBreaks().values()) {
            Player player = data.getPlayer();
            if (player == null || data.failed) continue;

            String pct = data.complete ? "READY" : df.format(data.getProgress() * 100.0) + "%";
            renderLabel(event, data, player.getName().getString(), pct);
        }

        if (!showDoubleMine.get()) return;

        for (BreakManager.BreakData data : BreakManager.INSTANCE.getSecondaryBreaks().values()) {
            Player player = data.getPlayer();
            if (player == null || mc.level.getBlockState(data.pos).isAir()) continue;

            renderLabel(event, data, player.getName().getString(), "DOUBLE");
        }
    }

    private void renderProgressBox(Render3DEvent event, BreakManager.BreakData data, Color side, Color line) {
        double p = data.getProgress();
        // Smooth ease-out expansion from center
        double eased = 1.0 - Math.pow(1.0 - p, 2.0);
        double half = Math.max(0.05, eased * 0.5);

        double cx = data.pos.getX() + 0.5;
        double cy = data.pos.getY() + 0.5;
        double cz = data.pos.getZ() + 0.5;

        AABB box = new AABB(cx - half, cy - half, cz - half, cx + half, cy + half, cz + half);
        event.renderer.box(box, side, line, shapeMode.get(), 0);
    }

    private void renderLabel(Render2DEvent event, BreakManager.BreakData data, String name, String status) {
        projected.set(data.pos.getX() + 0.5, data.pos.getY() + 0.5, data.pos.getZ() + 0.5);
        if (!NametagUtils.to2D(projected, textScale.get())) return;

        NametagUtils.begin(projected);
        TextRenderer tr = TextRenderer.get();
        tr.begin(event.graphics, 1.0, false, true);

        double nameW = tr.getWidth(name);
        double statusW = tr.getWidth(status);
        double h = tr.getHeight();

        tr.render(name, -nameW / 2.0, -h, nameColor.get(), true);
        tr.render(status, -statusW / 2.0, 1.0, percentColor.get(), true);

        tr.end();
        NametagUtils.end();
    }
}
