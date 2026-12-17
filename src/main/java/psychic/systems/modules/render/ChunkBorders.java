/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's Borders module.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import psychic.events.render.Render3DEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class ChunkBorders extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Boolean> chunkGrid = sgGeneral.add(new BoolSetting.Builder()
        .name("chunk-borders")
        .description("Draws 16x16 chunk boundaries around you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> regionGrid = sgGeneral.add(new BoolSetting.Builder()
        .name("region-borders")
        .description("Draws 512x512 (.mca region file) boundaries.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> mapArtGrid = sgGeneral.add(new BoolSetting.Builder()
        .name("map-art-borders")
        .description("Draws 128x128 vanilla map-art grid borders.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> highwayAxes = sgGeneral.add(new BoolSetting.Builder()
        .name("highway-axes")
        .description("Highlights X=0 and Z=0 world axes near your position.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> verticalSpan = sgGeneral.add(new IntSetting.Builder()
        .name("vertical-span")
        .description("Vertical height (blocks above & below player) to draw border walls.")
        .defaultValue(24)
        .range(4, 128)
        .sliderRange(8, 64)
        .build()
    );

    private final Setting<SettingColor> chunkColor = sgColors.add(new ColorSetting.Builder()
        .name("chunk-color")
        .description("Chunk border line color.")
        .defaultValue(new SettingColor(90, 210, 255, 190))
        .visible(chunkGrid::get)
        .build()
    );

    private final Setting<SettingColor> regionColor = sgColors.add(new ColorSetting.Builder()
        .name("region-color")
        .description("Region (.mca) border line color.")
        .defaultValue(new SettingColor(255, 85, 85, 220))
        .visible(regionGrid::get)
        .build()
    );

    private final Setting<SettingColor> mapArtColor = sgColors.add(new ColorSetting.Builder()
        .name("map-art-color")
        .description("MapArt 128x128 border color.")
        .defaultValue(new SettingColor(255, 215, 70, 200))
        .visible(mapArtGrid::get)
        .build()
    );

    private final Setting<SettingColor> axisColor = sgColors.add(new ColorSetting.Builder()
        .name("axis-color")
        .description("World X=0 / Z=0 axis highlight color.")
        .defaultValue(new SettingColor(115, 255, 130, 210))
        .visible(highwayAxes::get)
        .build()
    );

    public ChunkBorders() {
        super(Categories.Render, "borders", "Renders 3D chunk (16x16), region (512x512), map-art (128x128), and world-axis borders.", "chunk-borders");
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) return;

        int px = mc.player.blockPosition().getX();
        int py = mc.player.blockPosition().getY();
        int pz = mc.player.blockPosition().getZ();
        int span = verticalSpan.get();
        double minY = Math.max(mc.level.getMinY(), py - span);
        double maxY = Math.min(mc.level.getMaxY(), py + span);

        if (chunkGrid.get()) {
            int cx = Math.floorDiv(px, 16) * 16;
            int cz = Math.floorDiv(pz, 16) * 16;
            drawBoxFrame(event, cx, cz, 16, minY, maxY, chunkColor.get(), 4);
        }

        if (mapArtGrid.get()) {
            // Vanilla maps are offset by -64 on X/Z
            int mx = Math.floorDiv(px + 64, 128) * 128 - 64;
            int mz = Math.floorDiv(pz + 64, 128) * 128 - 64;
            drawBoxFrame(event, mx, mz, 128, minY, maxY, mapArtColor.get(), 16);
        }

        if (regionGrid.get()) {
            int rx = Math.floorDiv(px, 512) * 512;
            int rz = Math.floorDiv(pz, 512) * 512;
            drawBoxFrame(event, rx, rz, 512, minY, maxY, regionColor.get(), 32);
        }

        if (highwayAxes.get()) {
            Color c = axisColor.get();
            double y = py + 0.05;
            if (Math.abs(px) <= 96) {
                event.renderer.line(0.5, y, pz - 64.0, 0.5, y, pz + 64.0, c);
            }
            if (Math.abs(pz) <= 96) {
                event.renderer.line(px - 64.0, y, 0.5, px + 64.0, y, 0.5, c);
            }
        }
    }

    private void drawBoxFrame(Render3DEvent event, double x0, double z0, double size, double minY, double maxY, Color col, int yStep) {
        double x1 = x0 + size;
        double z1 = z0 + size;

        // Vertical corner pillars
        event.renderer.line(x0, minY, z0, x0, maxY, z0, col);
        event.renderer.line(x1, minY, z0, x1, maxY, z0, col);
        event.renderer.line(x0, minY, z1, x0, maxY, z1, col);
        event.renderer.line(x1, minY, z1, x1, maxY, z1, col);

        // Horizontal perimeter rings
        for (double y = Math.floor(minY / yStep) * yStep; y <= maxY; y += yStep) {
            if (y < minY) continue;
            event.renderer.line(x0, y, z0, x1, y, z0, col);
            event.renderer.line(x1, y, z0, x1, y, z1, col);
            event.renderer.line(x1, y, z1, x0, y, z1, col);
            event.renderer.line(x0, y, z1, x0, y, z0, col);
        }
    }
}
