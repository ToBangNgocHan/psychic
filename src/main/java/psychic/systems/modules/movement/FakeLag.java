/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's ModuleFakeLag.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.combat.AntiBot;
import psychic.systems.modules.combat.Teams;
import psychic.utils.render.color.SettingColor;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class FakeLag extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Dynamic only lags when an enemy player is within combat range; Constant always lags.")
        .defaultValue(Mode.Dynamic)
        .build()
    );

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("Maximum outgoing movement packet delay in milliseconds.")
        .defaultValue(250)
        .range(50, 1000)
        .sliderRange(50, 600)
        .build()
    );

    private final Setting<Double> minRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-range")
        .description("Minimum enemy distance to activate Dynamic FakeLag.")
        .defaultValue(2.0)
        .min(0)
        .sliderMax(10)
        .visible(() -> mode.get() == Mode.Dynamic)
        .build()
    );

    private final Setting<Double> maxRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-range")
        .description("Maximum enemy distance to activate Dynamic FakeLag.")
        .defaultValue(6.5)
        .min(1)
        .sliderMax(15)
        .visible(() -> mode.get() == Mode.Dynamic)
        .build()
    );

    private final Setting<Boolean> flushOnAttack = sgGeneral.add(new BoolSetting.Builder()
        .name("flush-on-attack")
        .description("Flushes queued movement packets right before attacking.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> flushOnAction = sgGeneral.add(new BoolSetting.Builder()
        .name("flush-on-action")
        .description("Flushes queued movement packets before using items or interacting with blocks.")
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

    private final Setting<Boolean> renderServerPos = sgRender.add(new BoolSetting.Builder()
        .name("render-server-pos")
        .description("Renders a 3D box at your real server-side position while lagging.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the server position box is rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(renderServerPos::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color of your server position box.")
        .defaultValue(new SettingColor(80, 210, 255, 40))
        .visible(renderServerPos::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color of your server position box.")
        .defaultValue(new SettingColor(80, 210, 255, 220))
        .visible(renderServerPos::get)
        .build()
    );

    private final Queue<QueuedPacket> packetQueue = new ConcurrentLinkedQueue<>();
    private volatile Vec3 serverPos;
    private volatile boolean flushing;

    public FakeLag() {
        super(Categories.Movement, "fake-lag", "Dynamically buffers outgoing movement packets during combat (LiquidBounce style).");
    }

    @Override
    public void onActivate() {
        packetQueue.clear();
        serverPos = mc.player != null ? mc.player.position() : null;
    }

    @Override
    public void onDeactivate() {
        flushAll();
        serverPos = null;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        packetQueue.clear();
        serverPos = null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onSendPacket(PacketEvent.Send event) {
        if (mc.player == null || mc.level == null) return;

        Packet<?> packet = event.packet;

        if (flushing) {
            trackServerPos(packet);
            return;
        }

        if (flushOnAttack.get() && packet instanceof ServerboundInteractPacket) {
            flushAll();
            return;
        }

        if (flushOnAction.get() && (packet instanceof ServerboundUseItemPacket
            || packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundPlayerActionPacket)) {
            flushAll();
            return;
        }

        if (packet instanceof ServerboundMovePlayerPacket) {
            if (shouldLag()) {
                event.cancel();
                packetQueue.add(new QueuedPacket(packet, System.currentTimeMillis()));
            } else {
                flushAll();
                trackServerPos(packet);
            }
        }
    }

    @EventHandler
    private void onReceivePacket(PacketEvent.Receive event) {
        if (mc.player == null) return;

        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            mc.execute(this::flushAll);
            return;
        }

        if (flushOnHurt.get() && event.packet instanceof ClientboundDamageEventPacket dmg && dmg.entityId() == mc.player.getId()) {
            mc.execute(this::flushAll);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) {
            packetQueue.clear();
            return;
        }

        if (!shouldLag()) {
            flushAll();
            return;
        }

        long cutoff = System.currentTimeMillis() - delay.get();
        flushOlderThan(cutoff);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderServerPos.get() || packetQueue.isEmpty() || mc.player == null) return;
        Vec3 pos = serverPos;
        if (pos == null) return;

        double halfW = mc.player.getBbWidth() / 2.0;
        double h = mc.player.getBbHeight();

        event.renderer.box(
            pos.x - halfW, pos.y, pos.z - halfW,
            pos.x + halfW, pos.y + h, pos.z + halfW,
            sideColor.get(), lineColor.get(), shapeMode.get(), 0
        );
    }

    private boolean shouldLag() {
        if (mc.player == null || mc.level == null) return false;
        if (mode.get() == Mode.Constant) return true;

        double minSq = minRange.get() * minRange.get();
        double maxSq = maxRange.get() * maxRange.get();

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isCreative() || player.isSpectator()) continue;
            if (AntiBot.isBot(player) || !Friends.get().shouldAttack(player) || Teams.isTeammate(player)) continue;

            double distSq = mc.player.distanceToSqr(player);
            if (distSq >= minSq && distSq <= maxSq) return true;
        }

        return false;
    }

    private void trackServerPos(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
            Vec3 base = serverPos != null ? serverPos : (mc.player != null ? mc.player.position() : Vec3.ZERO);
            serverPos = new Vec3(move.getX(base.x), move.getY(base.y), move.getZ(base.z));
        }
    }

    private void flushOlderThan(long cutoff) {
        if (mc.getConnection() == null || packetQueue.isEmpty()) return;

        flushing = true;
        try {
            while (!packetQueue.isEmpty()) {
                QueuedPacket head = packetQueue.peek();
                if (head == null || head.timestamp > cutoff) break;
                packetQueue.poll();
                mc.getConnection().send(head.packet);
                trackServerPos(head.packet);
            }
        } finally {
            flushing = false;
        }
    }

    private void flushAll() {
        if (mc.getConnection() == null) {
            packetQueue.clear();
            return;
        }

        flushing = true;
        try {
            QueuedPacket qp;
            while ((qp = packetQueue.poll()) != null) {
                mc.getConnection().send(qp.packet);
                trackServerPos(qp.packet);
            }
        } finally {
            flushing = false;
        }
    }

    @Override
    public String getInfoString() {
        return packetQueue.isEmpty() ? mode.get().name() : String.valueOf(packetQueue.size());
    }

    public enum Mode {
        Dynamic,
        Constant
    }

    private record QueuedPacket(Packet<?> packet, long timestamp) {
    }
}
