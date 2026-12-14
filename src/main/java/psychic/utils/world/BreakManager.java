/*
 * This file is part of the Psychic client.
 * Inspired by LeavesHack's BreakManager.
 */

package psychic.utils.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import psychic.Psychic;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static psychic.Psychic.mc;

public class BreakManager {
    public static final BreakManager INSTANCE = new BreakManager();

    private final Map<Integer, BreakData> primaryBreaks = new ConcurrentHashMap<>();
    private final Map<Integer, BreakData> secondaryBreaks = new ConcurrentHashMap<>();

    private BreakManager() {
    }

    public static void init() {
        Psychic.EVENT_BUS.subscribe(INSTANCE);
    }

    public Map<Integer, BreakData> getPrimaryBreaks() {
        return primaryBreaks;
    }

    public Map<Integer, BreakData> getSecondaryBreaks() {
        return secondaryBreaks;
    }

    public boolean isMining(BlockPos pos) {
        return isMining(pos, true);
    }

    public boolean isEnemyMining(BlockPos pos) {
        if (mc.player == null) return false;
        for (BreakData data : primaryBreaks.values()) {
            if (data == null || data.failed || data.complete) continue;
            if (data.entityId == mc.player.getId()) continue;
            if (data.pos.equals(pos)) return true;
        }
        return false;
    }

    public boolean isMining(BlockPos pos, boolean includeSelf) {
        if (mc.player == null) return false;
        for (BreakData data : primaryBreaks.values()) {
            if (data == null || data.failed || data.complete) continue;
            if (!includeSelf && data.entityId == mc.player.getId()) continue;
            if (data.pos.equals(pos)) return true;
        }
        return false;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        primaryBreaks.clear();
        secondaryBreaks.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();

        secondaryBreaks.entrySet().removeIf(entry -> {
            BreakData data = entry.getValue();
            return data == null
                || data.getPlayer() == null
                || mc.level.getBlockState(data.pos).isAir()
                || (now - data.startTimeMs) > Math.max(2000L, (long) (data.estimatedBreakMs * 2.0));
        });

        primaryBreaks.entrySet().removeIf(entry -> {
            BreakData data = entry.getValue();
            if (data == null || data.getPlayer() == null) return true;

            data.estimatedBreakMs = estimateBreakMs(data.pos);
            BlockState state = mc.level.getBlockState(data.pos);

            if (isUnbreakable(state, data.pos)) {
                data.complete = false;
                data.failed = true;
                return (now - data.startTimeMs) > 1500L;
            } else if (state.isAir()) {
                data.complete = true;
                data.failed = false;
                return (now - data.startTimeMs) > data.estimatedBreakMs + 1000L;
            } else if (!data.complete && (now - data.startTimeMs) > data.estimatedBreakMs * 1.6 + 500L) {
                data.failed = true;
                return true;
            }
            return false;
        });
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (mc.level == null || mc.player == null) return;
        if (!(event.packet instanceof ClientboundBlockDestructionPacket packet)) return;

        BlockPos pos = packet.getPos();
        if (pos == null) return;

        Entity entity = mc.level.getEntity(packet.getId());
        if (!(entity instanceof Player player)) return;

        if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > 64.0) return;

        int progress = packet.getProgress();
        BlockState state = mc.level.getBlockState(pos);
        if (isUnbreakable(state, pos)) return;

        // Track double-mine secondary slot when progress resets or advances on another block
        if (progress >= 0 && progress <= 9) {
            BreakData currentPrimary = primaryBreaks.get(player.getId());
            if (currentPrimary != null && !currentPrimary.failed && !currentPrimary.pos.equals(pos)) {
                secondaryBreaks.put(player.getId(), new BreakData(pos.immutable(), player.getId(), estimateBreakMs(pos), true));
            }
        }

        BreakData current = primaryBreaks.get(player.getId());
        if (current != null && !current.failed && current.pos.equals(pos)) {
            current.lastPacketProgress = progress;
            return;
        }

        primaryBreaks.put(player.getId(), new BreakData(pos.immutable(), player.getId(), estimateBreakMs(pos), false));
    }

    private boolean isUnbreakable(BlockState state, BlockPos pos) {
        return state.isAir() || state.getDestroySpeed(mc.level, pos) < 0;
    }

    private long estimateBreakMs(BlockPos pos) {
        if (mc.level == null || mc.player == null) return 1500L;
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir()) return 50L;

        FindItemResult bestTool = InvUtils.findFastestTool(state);
        int slot = bestTool.found() ? bestTool.slot() : mc.player.getInventory().getSelectedSlot();
        double delta = BlockUtils.getBreakDelta(slot, state);
        if (delta <= 0) return 2000L;

        double ticks = Math.ceil(1.0 / delta);
        return Math.max(50L, (long) (ticks * 50.0));
    }

    public static class BreakData {
        public final BlockPos pos;
        public final int entityId;
        public final long startTimeMs;
        public final boolean secondary;
        public long estimatedBreakMs;
        public int lastPacketProgress;
        public boolean complete;
        public boolean failed;

        public BreakData(BlockPos pos, int entityId, long estimatedBreakMs, boolean secondary) {
            this.pos = pos;
            this.entityId = entityId;
            this.startTimeMs = System.currentTimeMillis();
            this.estimatedBreakMs = Math.max(50L, estimatedBreakMs);
            this.secondary = secondary;
        }

        public Player getPlayer() {
            if (mc.level == null) return null;
            Entity e = mc.level.getEntity(entityId);
            return e instanceof Player p ? p : null;
        }

        public double getProgress() {
            if (complete) return 1.0;
            long elapsed = System.currentTimeMillis() - startTimeMs;
            return Math.max(0.0, Math.min(1.0, (double) elapsed / (double) Math.max(50L, estimatedBreakMs)));
        }
    }
}
