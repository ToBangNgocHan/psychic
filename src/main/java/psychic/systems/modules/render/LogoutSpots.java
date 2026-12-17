/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render;

import psychic.events.entity.EntityAddedEvent;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.Renderer2D;
import psychic.renderer.ShapeMode;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class LogoutSpots extends Module {
    private static final Color GREEN = new Color(25, 225, 25);
    private static final Color ORANGE = new Color(225, 105, 25);
    private static final Color RED = new Color(225, 25, 25);

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    // General

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("The scale.")
        .defaultValue(1)
        .min(0)
        .build()
    );

    private final Setting<Boolean> fullHeight = sgGeneral.add(new BoolSetting.Builder()
        .name("full-height")
        .description("Displays the height as the player's full height.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showTime = sgGeneral.add(new BoolSetting.Builder()
        .name("show-time")
        .description("RusherHack-style elapsed timer showing how long ago the player logged out.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showTracer = sgRender.add(new BoolSetting.Builder()
        .name("tracer")
        .description("Draws a 3D tracer line to each logout spot.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> chatAlerts = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-alerts")
        .description("Logs coordinates to chat when a nearby player logs out or returns.")
        .defaultValue(true)
        .build()
    );

    // Render

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the shapes are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("The side color.")
        .defaultValue(new SettingColor(255, 0, 255, 55))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("The line color.")
        .defaultValue(new SettingColor(255, 0, 255))
        .build()
    );

    private final Setting<SettingColor> nameColor = sgRender.add(new ColorSetting.Builder()
        .name("name-color")
        .description("The name color.")
        .defaultValue(new SettingColor(255, 255, 255))
        .build()
    );

    private final Setting<SettingColor> nameBackgroundColor = sgRender.add(new ColorSetting.Builder()
        .name("name-background-color")
        .description("The name background color.")
        .defaultValue(new SettingColor(0, 0, 0, 75))
        .build()
    );

    private final List<Entry> players = new ArrayList<>();

    private final List<PlayerInfo> lastPlayerList = new ArrayList<>();
    private final List<Player> lastPlayers = new ArrayList<>();

    private int timer;
    private DimensionType lastDimension;

    public LogoutSpots() {
        super(Categories.Render, "logouts", "Displays a box where another player has logged out at.", "logout-spots");
        lineColor.onChanged();
    }

    @Override
    public void onActivate() {
        lastPlayerList.addAll(mc.getConnection().getOnlinePlayers());
        updateLastPlayers();

        timer = 10;
        lastDimension = mc.level.dimensionType();
    }

    @Override
    public void onDeactivate() {
        players.clear();
        lastPlayerList.clear();
    }

    private void updateLastPlayers() {
        lastPlayers.clear();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Player player) lastPlayers.add(player);
        }
    }

    @EventHandler
    private void onEntityAdded(EntityAddedEvent event) {
        if (event.entity instanceof Player) {
            int toRemove = -1;

            for (int i = 0; i < players.size(); i++) {
                if (players.get(i).uuid.equals(event.entity.getUUID())) {
                    toRemove = i;
                    break;
                }
            }

            if (toRemove != -1) {
                Entry returned = players.remove(toRemove);
                if (chatAlerts.get()) {
                    info("(highlight)%s(default) logged back in at %.0f, %.0f, %.0f.", returned.name, returned.x, returned.y, returned.z);
                }
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.getConnection().getOnlinePlayers().size() != lastPlayerList.size()) {
            for (PlayerInfo entry : lastPlayerList) {
                if (mc.getConnection().getOnlinePlayers().stream().anyMatch(playerListEntry -> playerListEntry.getProfile().equals(entry.getProfile())))
                    continue;

                for (Player player : lastPlayers) {
                    if (player.getUUID().equals(entry.getProfile().id())) {
                        add(new Entry(player));
                    }
                }
            }

            lastPlayerList.clear();
            lastPlayerList.addAll(mc.getConnection().getOnlinePlayers());
            updateLastPlayers();
        }

        if (timer <= 0) {
            updateLastPlayers();
            timer = 10;
        } else {
            timer--;
        }

        DimensionType dimension = mc.level.dimensionType();
        if (dimension != lastDimension) players.clear();
        lastDimension = dimension;
    }

    private void add(Entry entry) {
        players.removeIf(player -> player.uuid.equals(entry.uuid));
        players.add(entry);
        if (chatAlerts.get()) {
            info("(highlight)%s(default) logged out at %.0f, %.0f, %.0f (%d HP).", entry.name, entry.x, entry.y, entry.z, entry.health);
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        for (Entry player : players) player.render3D(event);
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        for (Entry player : players) player.render2D(event.graphics);
    }

    @Override
    public String getInfoString() {
        return Integer.toString(players.size());
    }

    private static final Vector3d pos = new Vector3d();

    private class Entry {
        public final double x, y, z;
        public final double xWidth, zWidth, halfWidth, height;

        public final UUID uuid;
        public final String name;
        public final int health, maxHealth;
        public final String healthText;
        public final long loggedOutAtMs;

        public Entry(Player entity) {
            halfWidth = entity.getBbWidth() / 2;
            x = entity.getX() - halfWidth;
            y = entity.getY();
            z = entity.getZ() - halfWidth;

            xWidth = entity.getBoundingBox().getXsize();
            zWidth = entity.getBoundingBox().getZsize();
            height = entity.getBoundingBox().getYsize();

            uuid = entity.getUUID();
            name = entity.getName().getString();
            health = Math.round(entity.getHealth() + entity.getAbsorptionAmount());
            maxHealth = Math.round(entity.getMaxHealth() + entity.getAbsorptionAmount());

            healthText = " " + health;
            loggedOutAtMs = System.currentTimeMillis();
        }

        public void render3D(Render3DEvent event) {
            if (fullHeight.get())
                event.renderer.box(x, y, z, x + xWidth, y + height, z + zWidth, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
            else
                event.renderer.sideHorizontal(x, y, z, x + xWidth, z, sideColor.get(), lineColor.get(), shapeMode.get());

            if (showTracer.get()) {
                event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x + halfWidth, y + height * 0.5, z + halfWidth, lineColor.get());
            }
        }

        public void render2D(GuiGraphicsExtractor graphics) {
            if (!PlayerUtils.isWithinCamera(x, y, z, mc.options.renderDistance().get() * 16)) return;

            TextRenderer text = TextRenderer.get();
            double scale = LogoutSpots.this.scale.get();
            pos.set(x + halfWidth, y + height + 0.5, z + halfWidth);

            if (!NametagUtils.to2D(pos, scale)) return;

            NametagUtils.begin(pos, graphics);

            // Compute health things
            double healthPercentage = (double) health / maxHealth;

            // Get health color
            Color healthColor;
            if (healthPercentage <= 0.333) healthColor = RED;
            else if (healthPercentage <= 0.666) healthColor = ORANGE;
            else healthColor = GREEN;

            String timeText = "";
            if (showTime.get()) {
                long secs = Math.max(0L, (System.currentTimeMillis() - loggedOutAtMs) / 1000L);
                timeText = secs >= 60 ? " (" + (secs / 60) + "m" + (secs % 60) + "s)" : " (" + secs + "s)";
            }

            // Render background
            double i = (text.getWidth(name) + text.getWidth(healthText) + text.getWidth(timeText)) / 2.0;
            Renderer2D.COLOR.begin();
            Renderer2D.COLOR.quad(-i, 0, i * 2, text.getHeight(), nameBackgroundColor.get());
            Renderer2D.COLOR.render();

            // Render name, health, and elapsed time texts
            text.beginBig(graphics);
            double hX = text.render(name, -i, 0, nameColor.get());
            double tX = text.render(healthText, hX, 0, healthColor);
            if (!timeText.isEmpty()) text.render(timeText, tX, 0, Color.LIGHT_GRAY);
            text.end();

            NametagUtils.end(graphics);
        }
    }
}
