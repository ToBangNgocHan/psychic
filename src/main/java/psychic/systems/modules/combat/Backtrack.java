/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's ModuleBacktrack.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.SettingColor;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class Backtrack extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("Maximum time in milliseconds to delay target position packets.")
        .defaultValue(150)
        .range(0, 600)
        .sliderRange(20, 400)
        .build()
    );

    private final Setting<Double> minRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-range")
        .description("Minimum distance to the target before backtracking activates.")
        .defaultValue(1.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<Double> maxRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-range")
        .description("Maximum distance to the target before queued packets are flushed.")
        .defaultValue(5.0)
        .min(1)
        .sliderMax(8)
        .build()
    );

    private final Setting<Integer> trackingTime = sgGeneral.add(new IntSetting.Builder()
        .name("tracking-time")
        .description("How long (ms) to keep backtracking a target after your last hit.")
        .defaultValue(2000)
        .range(250, 5000)
        .sliderRange(500, 4000)
        .build()
    );

    private final Setting<Boolean> smartFlush = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-flush")
        .description("Flushes packets immediately if the target's real server position moves closer to you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> flushOnHurt = sgGeneral.add(new BoolSetting.Builder()
        .name("flush-on-hurt")
        .description("Flushes queued packets when you take damage.")
        .defaultValue(true)
        .build()
    );

    // Render

    private final Setting<Boolean> renderBox = sgRender.add(new BoolSetting.Builder()
        .name("render-box")
        .description("Renders a 3D box at the target's real server-side position.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the server position box is rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(renderBox::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color of the target server position box.")
        .defaultValue(new SettingColor(145, 61, 226, 45))
        .visible(renderBox::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color of the target server position box.")
        .defaultValue(new SettingColor(145, 61, 226, 220))
        .visible(renderBox::get)
        .build()
    );

    private final Queue<DelayedPacket> packetQueue = new ConcurrentLinkedQueue<>();
    private volatile LivingEntity target;
    private volatile Vec3 realPos;
    private volatile long lastAttackTime;
    private volatile boolean flushing;

    public Backtrack() {
        super(Categories.Combat, "backtrack", "Delays incoming target position packets to hit enemies at recent positions.");
    }

    @Override
    public void onDeactivate() {
        flushAll();
        clearTarget();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        packetQueue.clear();
        clearTarget();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!(event.entity instanceof LivingEntity living)) return;
        if (living == mc.player || !living.isAlive()) return;
        if (AntiBot.isBot(living)) return;
        if (living instanceof Player player) {
            if (!Friends.get().shouldAttack(player)) return;
            if (Teams.isTeammate(player)) return;
        }

        if (target != living) {
            flushAll();
            target = living;
            realPos = living.position();
        }

        lastAttackTime = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onReceivePacket(PacketEvent.Receive event) {
        if (flushing || mc.player == null || mc.level == null) return;

        Packet<?> packet = event.packet;

        // Always flush on critical world/player state packets
        if (packet instanceof ClientboundDisconnectPacket
            || packet instanceof ClientboundRespawnPacket
            || packet instanceof ClientboundPlayerPositionPacket) {
            scheduleFlushAll();
            return;
        }

        if (flushOnHurt.get() && packet instanceof ClientboundDamageEventPacket dmg && dmg.entityId() == mc.player.getId()) {
            scheduleFlushAll();
            return;
        }

        LivingEntity currentTarget = target;
        if (currentTarget == null || !currentTarget.isAlive()) return;

        long now = System.currentTimeMillis();
        if (now - lastAttackTime > trackingTime.get()) {
            scheduleFlushAll();
            return;
        }

        // Track real server-side position updates for the target
        boolean isTargetPosPacket = false;
        Vec3 updatedPos = realPos != null ? realPos : currentTarget.position();

        if (packet instanceof ClientboundMoveEntityPacket move) {
            Entity entity = move.getEntity(mc.level);
            if (entity != null && entity.getId() == currentTarget.getId()) {
                isTargetPosPacket = true;
                if (move.hasPosition()) {
                    updatedPos = updatedPos.add(move.getXa() / 4096.0, move.getYa() / 4096.0, move.getZa() / 4096.0);
                }
            }
        } else if (packet instanceof ClientboundEntityPositionSyncPacket sync && sync.id() == currentTarget.getId()) {
            isTargetPosPacket = true;
            updatedPos = sync.values().position();
        } else if (packet instanceof ClientboundTeleportEntityPacket tp && tp.id() == currentTarget.getId()) {
            isTargetPosPacket = true;
            updatedPos = tp.change().position();
        }

        if (!isTargetPosPacket) return;

        realPos = updatedPos;

        double realDist = mc.player.position().distanceTo(updatedPos);
        double clientDist = mc.player.position().distanceTo(currentTarget.position());

        if (realDist > maxRange.get() || realDist < minRange.get()) {
            scheduleFlushAll();
            return;
        }

        // LiquidBounce smart-flush: release immediately if enemy actually stepped closer to us
        if (smartFlush.get() && realDist < clientDist - 0.05) {
            scheduleFlushAll();
            return;
        }

        event.cancel();
        packetQueue.add(new DelayedPacket(packet, now));
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) {
            packetQueue.clear();
            clearTarget();
            return;
        }

        LivingEntity currentTarget = target;
        long now = System.currentTimeMillis();

        if (currentTarget == null
            || !currentTarget.isAlive()
            || now - lastAttackTime > trackingTime.get()
            || mc.player.distanceTo(currentTarget) > maxRange.get() + 2.0) {
            flushAll();
            clearTarget();
            return;
        }

        flushOlderThan(now - delay.get());
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderBox.get() || packetQueue.isEmpty()) return;

        LivingEntity currentTarget = target;
        Vec3 pos = realPos;
        if (currentTarget == null || pos == null || !currentTarget.isAlive()) return;

        double halfW = currentTarget.getBbWidth() / 2.0;
        double h = currentTarget.getBbHeight();

        event.renderer.box(
            pos.x - halfW, pos.y, pos.z - halfW,
            pos.x + halfW, pos.y + h, pos.z + halfW,
            sideColor.get(), lineColor.get(), shapeMode.get(), 0
        );
    }

    private void scheduleFlushAll() {
        if (packetQueue.isEmpty()) return;
        mc.execute(this::flushAll);
    }

    private void flushOlderThan(long cutoff) {
        ClientPacketListener conn = mc.getConnection();
        if (conn == null || packetQueue.isEmpty()) return;

        flushing = true;
        try {
            while (!packetQueue.isEmpty()) {
                DelayedPacket head = packetQueue.peek();
                if (head == null || head.timestamp > cutoff) break;
                packetQueue.poll();
                handlePacket(head.packet, conn);
            }
        } finally {
            flushing = false;
        }
    }

    private void flushAll() {
        ClientPacketListener conn = mc.getConnection();
        if (conn == null) {
            packetQueue.clear();
            return;
        }

        flushing = true;
        try {
            DelayedPacket dp;
            while ((dp = packetQueue.poll()) != null) {
                handlePacket(dp.packet, conn);
            }
        } finally {
            flushing = false;
        }
    }

    @SuppressWarnings("unchecked")
    private static void handlePacket(Packet<?> packet, ClientPacketListener listener) {
        try {
            ((Packet<ClientGamePacketListener>) packet).handle(listener);
        } catch (Exception ignored) {
        }
    }

    private void clearTarget() {
        target = null;
        realPos = null;
    }

    @Override
    public String getInfoString() {
        return packetQueue.isEmpty() ? delay.get() + "ms" : packetQueue.size() + " | " + delay.get() + "ms";
    }

    private record DelayedPacket(Packet<?> packet, long timestamp) {
    }
}
