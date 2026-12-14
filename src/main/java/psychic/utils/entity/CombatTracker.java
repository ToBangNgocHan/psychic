/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's CombatManager.
 */

package psychic.utils.entity;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import psychic.Psychic;
import psychic.events.game.GameJoinedEvent;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.utils.Utils;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static psychic.Psychic.mc;

public class CombatTracker {
    private static final long TARGET_EXPIRE_MS = 15_000L;

    private static final Object2IntMap<UUID> totemPops = new Object2IntOpenHashMap<>();
    private static final Map<UUID, Long> attackedPlayers = new ConcurrentHashMap<>();
    private static final Set<UUID> deadTracked = new HashSet<>();
    private static final List<Consumer<Player>> killListeners = new ArrayList<>();

    private static int kills = 0;
    private static int deaths = 0;
    private static int killStreak = 0;
    private static int bestStreak = 0;
    private static boolean wasPlayerDead = false;

    private static @Nullable UUID lastTargetUuid;
    private static long lastTargetTime;

    private CombatTracker() {
    }

    public static void init() {
        Psychic.EVENT_BUS.subscribe(CombatTracker.class);
    }

    public static void addKillListener(Consumer<Player> listener) {
        killListeners.add(listener);
    }

    public static int getPops(Player player) {
        if (player == null) return 0;
        return totemPops.getOrDefault(player.getUUID(), 0);
    }

    public static int getKills() {
        return kills;
    }

    public static int getDeaths() {
        return deaths;
    }

    public static int getKillStreak() {
        return killStreak;
    }

    public static int getBestStreak() {
        return bestStreak;
    }

    public static double getKD() {
        return deaths == 0 ? kills : (double) kills / deaths;
    }

    public static void resetStats() {
        kills = 0;
        deaths = 0;
        killStreak = 0;
        bestStreak = 0;
    }

    public static @Nullable Player getLastTarget() {
        if (!Utils.canUpdate() || lastTargetUuid == null) return null;
        if (System.currentTimeMillis() - lastTargetTime > TARGET_EXPIRE_MS) {
            lastTargetUuid = null;
            return null;
        }
        Player player = mc.level.getPlayerByUUID(lastTargetUuid);
        if (player == null || player.isDeadOrDying() || player.getHealth() <= 0) return null;
        return player;
    }

    public static boolean wasRecentlyAttacked(Player player) {
        if (player == null) return false;
        Long time = attackedPlayers.get(player.getUUID());
        return time != null && System.currentTimeMillis() - time <= TARGET_EXPIRE_MS;
    }

    @EventHandler
    private static void onGameJoin(GameJoinedEvent event) {
        totemPops.clear();
        attackedPlayers.clear();
        deadTracked.clear();
        lastTargetUuid = null;
        wasPlayerDead = false;
    }

    @EventHandler
    private static void onGameLeave(GameLeftEvent event) {
        totemPops.clear();
        attackedPlayers.clear();
        deadTracked.clear();
        lastTargetUuid = null;
        wasPlayerDead = false;
    }

    @EventHandler
    private static void onPacketReceive(PacketEvent.Receive event) {
        if (!Utils.canUpdate()) return;

        if (event.packet instanceof ClientboundEntityEventPacket packet
            && packet.getEventId() == EntityEvent.PROTECTED_FROM_DEATH
            && packet.getEntity(mc.level) instanceof Player player) {
            totemPops.put(player.getUUID(), totemPops.getOrDefault(player.getUUID(), 0) + 1);
        }
    }

    @EventHandler
    private static void onPacketSend(PacketEvent.Send event) {
        if (!Utils.canUpdate()) return;

        if (event.packet instanceof ServerboundAttackPacket(int entityId)) {
            Entity entity = mc.level.getEntity(entityId);
            if (entity instanceof Player player && player != mc.player) {
                long now = System.currentTimeMillis();
                attackedPlayers.put(player.getUUID(), now);
                lastTargetUuid = player.getUUID();
                lastTargetTime = now;
            }
        }
    }

    @EventHandler
    private static void onTick(TickEvent.Post event) {
        if (!Utils.canUpdate()) return;

        long now = System.currentTimeMillis();
        attackedPlayers.entrySet().removeIf(e -> now - e.getValue() > TARGET_EXPIRE_MS);

        boolean playerDead = mc.player.isDeadOrDying() || mc.player.getHealth() <= 0;
        if (playerDead && !wasPlayerDead) {
            deaths++;
            killStreak = 0;
            totemPops.removeInt(mc.player.getUUID());
        }
        wasPlayerDead = playerDead;

        for (Player player : mc.level.players()) {
            if (player == mc.player) continue;

            UUID uuid = player.getUUID();
            boolean isDead = player.isDeadOrDying() || player.getHealth() <= 0;

            if (isDead) {
                if (deadTracked.add(uuid)) {
                    totemPops.removeInt(uuid);
                    if (attackedPlayers.remove(uuid) != null) {
                        kills++;
                        killStreak++;
                        if (killStreak > bestStreak) bestStreak = killStreak;
                        for (Consumer<Player> listener : killListeners) {
                            listener.accept(player);
                        }
                    }
                }
            } else {
                deadTracked.remove(uuid);
            }
        }
    }
}
