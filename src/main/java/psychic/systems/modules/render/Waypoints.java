/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 */

package psychic.systems.modules.render;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import psychic.Psychic;
import psychic.events.game.GameJoinedEvent;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.gui.GuiTheme;
import psychic.gui.widgets.WWidget;
import psychic.gui.widgets.containers.WHorizontalList;
import psychic.gui.widgets.containers.WTable;
import psychic.gui.widgets.containers.WVerticalList;
import psychic.gui.widgets.input.WTextBox;
import psychic.gui.widgets.pressable.WButton;
import psychic.gui.widgets.pressable.WCheckbox;
import psychic.gui.widgets.pressable.WMinus;
import psychic.renderer.Renderer2D;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.Utils;
import psychic.utils.player.ChatUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.Dimension;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Waypoints extends Module {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> renderBeam = sgRender.add(new BoolSetting.Builder()
        .name("beacon-beam")
        .description("Renders a vertical beacon column at each waypoint.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderBox = sgRender.add(new BoolSetting.Builder()
        .name("box")
        .description("RusherHack-style 3D player-sized box at the exact waypoint coordinate.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderTracer = sgRender.add(new BoolSetting.Builder()
        .name("tracer")
        .description("Draws a 3D tracer line to visible waypoints.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> autoDeathWaypoint = sgGeneral.add(new BoolSetting.Builder()
        .name("death-waypoints")
        .description("RusherHack-style auto Death Waypoint: automatically records your coordinates when you die.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderLabel = sgRender.add(new BoolSetting.Builder()
        .name("world-labels")
        .description("Renders 2D floating name and distance labels.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> netherConversion = sgGeneral.add(new BoolSetting.Builder()
        .name("nether-overworld-sync")
        .description("Shows Overworld waypoints scaled 1:8 in the Nether and vice versa.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> maxDistance = sgGeneral.add(new IntSetting.Builder()
        .name("max-distance")
        .description("Maximum render distance in blocks (0 = unlimited).")
        .defaultValue(0)
        .min(0)
        .sliderMax(10000)
        .build()
    );

    private final Setting<Double> labelScale = sgRender.add(new DoubleSetting.Builder()
        .name("label-scale")
        .description("Scale of floating waypoint labels.")
        .defaultValue(1.0)
        .range(0.5, 2.5)
        .sliderRange(0.5, 2.0)
        .build()
    );

    private final Setting<SettingColor> defaultColor = sgRender.add(new ColorSetting.Builder()
        .name("default-color")
        .description("Color used for new waypoints.")
        .defaultValue(new SettingColor(90, 210, 255, 220))
        .build()
    );

    private final Setting<SettingColor> labelBgColor = sgRender.add(new ColorSetting.Builder()
        .name("label-background")
        .description("Background color behind waypoint labels.")
        .defaultValue(new SettingColor(12, 14, 22, 165))
        .build()
    );

    private final List<Waypoint> waypoints = new ArrayList<>();
    private final Vector3d pos3d = new Vector3d();
    private String loadedWorld = "";
    private boolean wasDead;

    public Waypoints() {
        super(Categories.Render, "waypoints", "Persistent per-world 3D waypoints with beacon beams and distance labels.", "wp");
    }

    @Override
    public void onActivate() {
        loadForCurrentWorld();
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        loadForCurrentWorld();
    }

    public List<Waypoint> getWaypoints() {
        ensureLoaded();
        return waypoints;
    }

    public void addWaypoint(String name, BlockPos pos, Dimension dim, Color color) {
        ensureLoaded();
        String cleanName = (name == null || name.isBlank()) ? ("WP " + (waypoints.size() + 1)) : name.trim();
        waypoints.add(new Waypoint(cleanName, pos.getX(), pos.getY(), pos.getZ(), dim.name(), color.r, color.g, color.b, true));
        saveForCurrentWorld();
    }

    public void removeWaypoint(Waypoint wp) {
        if (waypoints.remove(wp)) {
            saveForCurrentWorld();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!autoDeathWaypoint.get() || mc.player == null || mc.level == null) return;
        boolean dead = mc.player.isDeadOrDying() || mc.player.getHealth() <= 0.0f;
        if (dead && !wasDead) {
            BlockPos pos = mc.player.blockPosition();
            Dimension dim = PlayerUtils.getDimension();
            String label = "Death (" + java.time.LocalTime.now().withNano(0) + ")";
            addWaypoint(label, pos, dim, new Color(255, 65, 75, 235));
            info("Saved death waypoint at (highlight)%d, %d, %d(default) [%s].", pos.getX(), pos.getY(), pos.getZ(), dim.name());
        }
        wasDead = dead;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if ((!renderBeam.get() && !renderBox.get() && !renderTracer.get()) || mc.player == null || mc.level == null) return;
        ensureLoaded();

        Dimension currentDim = PlayerUtils.getDimension();
        int maxDist = maxDistance.get();
        int minY = mc.level.getMinY();
        int maxY = minY + mc.level.dimensionType().height();

        for (Waypoint wp : waypoints) {
            if (!wp.visible) continue;
            double[] coords = resolveCoords(wp, currentDim);
            if (coords == null) continue;

            double dist = Math.hypot(coords[0] - mc.player.getX(), coords[2] - mc.player.getZ());
            if (maxDist > 0 && dist > maxDist) continue;

            Color c = wp.toColor(110);
            Color line = wp.toColor(235);
            double x = coords[0];
            double y = coords[1];
            double z = coords[2];

            if (renderBeam.get()) {
                event.renderer.box(x - 0.16, minY, z - 0.16, x + 0.16, maxY, z + 0.16, c, line, psychic.renderer.ShapeMode.Both, 0);
            }
            if (renderBox.get()) {
                event.renderer.box(x - 0.35, y, z - 0.35, x + 0.35, y + 1.8, z + 0.35, c, line, psychic.renderer.ShapeMode.Both, 0);
            }
            if (renderTracer.get()) {
                event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x, y + 0.9, z, line);
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!renderLabel.get() || mc.player == null || mc.level == null) return;
        ensureLoaded();

        Dimension currentDim = PlayerUtils.getDimension();
        int maxDist = maxDistance.get();
        double scale = labelScale.get();

        for (Waypoint wp : waypoints) {
            if (!wp.visible) continue;
            double[] coords = resolveCoords(wp, currentDim);
            if (coords == null) continue;

            double dx = coords[0] - mc.player.getX();
            double dy = coords[1] - mc.player.getY();
            double dz = coords[2] - mc.player.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (maxDist > 0 && dist > maxDist) continue;

            pos3d.set(coords[0], coords[1] + 1.5, coords[2]);
            if (!NametagUtils.to2D(pos3d, scale, false)) continue;

            String text = String.format("%s [%.0fm]", wp.name, dist);

            NametagUtils.begin(pos3d, event.graphics);
            TextRenderer tr = TextRenderer.get();
            tr.begin(event.graphics, 1.0, false, true);

            double textW = tr.getWidth(text);
            double textH = tr.getHeight();
            double padX = 4.0;
            double padY = 2.5;

            double bx = -textW / 2.0 - padX;
            double by = -textH - padY * 2.0;
            double bw = textW + padX * 2.0;
            double bh = textH + padY * 2.0;

            Renderer2D.COLOR.begin();
            Renderer2D.COLOR.quad(bx, by, bw, bh, labelBgColor.get());
            Renderer2D.COLOR.quad(bx, by, 2.0, bh, wp.toColor(255));
            Renderer2D.COLOR.render();

            tr.render(text, -textW / 2.0, by + padY, wp.toColor(255), true);
            tr.end();
            NametagUtils.end(event.graphics);
        }
    }

    private double[] resolveCoords(Waypoint wp, Dimension currentDim) {
        Dimension wpDim;
        try {
            wpDim = Dimension.valueOf(wp.dimension);
        } catch (Exception _) {
            wpDim = Dimension.Overworld;
        }

        if (wpDim == currentDim) {
            return new double[]{wp.x + 0.5, wp.y, wp.z + 0.5};
        }
        if (!netherConversion.get()) return null;

        if (wpDim == Dimension.Overworld && currentDim == Dimension.Nether) {
            return new double[]{wp.x / 8.0 + 0.5, wp.y, wp.z / 8.0 + 0.5};
        }
        if (wpDim == Dimension.Nether && currentDim == Dimension.Overworld) {
            return new double[]{wp.x * 8.0 + 0.5, wp.y, wp.z * 8.0 + 0.5};
        }
        return null;
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        ensureLoaded();
        WVerticalList list = theme.verticalList();

        WHorizontalList addRow = list.add(theme.horizontalList()).expandX().widget();
        WTextBox nameBox = addRow.add(theme.textBox("", "Waypoint name")).expandX().widget();
        WButton addHere = addRow.add(theme.button("Add Current Pos")).widget();

        WTable table = list.add(theme.table()).expandX().widget();

        Runnable rebuild = () -> {
            table.clear();
            for (Waypoint wp : new ArrayList<>(waypoints)) {
                WCheckbox vis = table.add(theme.checkbox(wp.visible)).widget();
                vis.action = () -> {
                    wp.visible = vis.checked;
                    saveForCurrentWorld();
                };

                table.add(theme.label(wp.name)).padRight(8);
                table.add(theme.label(wp.x + ", " + wp.y + ", " + wp.z + " (" + wp.dimension + ")")).expandCellX().padRight(8);

                WButton copyBtn = table.add(theme.button("Copy")).widget();
                copyBtn.action = () -> {
                    mc.keyboardHandler.setClipboard(wp.x + " " + wp.y + " " + wp.z);
                    ChatUtils.infoPrefix("Waypoints", "Copied coordinates for (highlight)%s(default).", wp.name);
                };

                WMinus del = table.add(theme.minus()).widget();
                del.action = () -> {
                    removeWaypoint(wp);
                    if (mc.gui.screen() != null) mc.gui.screen().init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                };
                table.row();
            }
        };

        addHere.action = () -> {
            if (mc.player == null) return;
            addWaypoint(nameBox.get(), mc.player.blockPosition(), PlayerUtils.getDimension(), defaultColor.get());
            nameBox.set("");
            rebuild.run();
        };

        rebuild.run();
        return list;
    }

    private void ensureLoaded() {
        String world = currentWorldKey();
        if (!world.equals(loadedWorld)) {
            loadForCurrentWorld();
        }
    }

    private String currentWorldKey() {
        if (mc == null || mc.level == null) return "global";
        String name = Utils.getFileWorldName();
        return (name == null || name.isBlank()) ? "global" : name;
    }

    private Path getStorageFile(String worldKey) {
        return Path.of(Psychic.FOLDER.getPath(), "waypoints", worldKey + ".json");
    }

    private void loadForCurrentWorld() {
        loadedWorld = currentWorldKey();
        waypoints.clear();

        Path file = getStorageFile(loadedWorld);
        if (!Files.exists(file)) return;

        try (BufferedReader reader = Files.newBufferedReader(file)) {
            List<Waypoint> loaded = GSON.fromJson(reader, new TypeToken<List<Waypoint>>() {}.getType());
            if (loaded != null) waypoints.addAll(loaded);
        } catch (Exception e) {
            Psychic.LOG.error("Error loading waypoints from '{}'", file, e);
        }
    }

    private void saveForCurrentWorld() {
        Path file = getStorageFile(currentWorldKey());
        try {
            Files.createDirectories(file.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(file)) {
                GSON.toJson(waypoints, writer);
            }
        } catch (IOException e) {
            Psychic.LOG.error("Error saving waypoints to '{}'", file, e);
        }
    }

    @Override
    public String getInfoString() {
        return String.valueOf(waypoints.size());
    }

    public static class Waypoint {
        public String name;
        public int x, y, z;
        public String dimension;
        public int r, g, b;
        public boolean visible;

        public Waypoint(String name, int x, int y, int z, String dimension, int r, int g, int b, boolean visible) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.dimension = dimension;
            this.r = r;
            this.g = g;
            this.b = b;
            this.visible = visible;
        }

        public Color toColor(int alpha) {
            return new Color(r, g, b, alpha);
        }
    }
}
