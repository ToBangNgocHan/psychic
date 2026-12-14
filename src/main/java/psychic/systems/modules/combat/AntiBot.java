/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's AntiBot.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import psychic.events.game.GameJoinedEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.entity.EntityUtils;
import psychic.utils.entity.fakeplayer.FakePlayerEntity;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class AntiBot extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Detection method used to identify anti-cheat bots.")
        .defaultValue(Mode.TabList)
        .build()
    );

    private final Setting<Boolean> removeFromWorld = sgGeneral.add(new BoolSetting.Builder()
        .name("remove")
        .description("Removes detected bots from the client world.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> notifyChat = sgGeneral.add(new BoolSetting.Builder()
        .name("notify")
        .description("Logs detected bots in chat.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> clearInterval = sgGeneral.add(new IntSetting.Builder()
        .name("clear-interval")
        .description("Seconds before clearing the detected bot cache (0 to disable).")
        .defaultValue(15)
        .min(0)
        .sliderMax(60)
        .build()
    );

    private final Set<UUID> bots = new HashSet<>();
    private int ticks;

    public AntiBot() {
        super(Categories.Combat, "anti-bot", "Detects and ignores server anti-cheat bots.");
    }

    @Override
    public void onActivate() {
        bots.clear();
        ticks = 0;
    }

    @Override
    public void onDeactivate() {
        bots.clear();
    }

    @EventHandler
    private void onGameJoin(GameJoinedEvent event) {
        bots.clear();
        ticks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;

        if (clearInterval.get() > 0 && ++ticks >= clearInterval.get() * 20) {
            bots.clear();
            ticks = 0;
        }

        for (Player player : mc.level.players()) {
            if (player == mc.player || player instanceof FakePlayerEntity) continue;
            if (bots.contains(player.getUUID())) continue;

            if (checkBot(player)) {
                bots.add(player.getUUID());
                if (notifyChat.get()) info("Detected bot: (highlight)%s(default).", player.getName().getString());
                if (removeFromWorld.get()) {
                    mc.level.removeEntity(player.getId(), Entity.RemovalReason.DISCARDED);
                }
            }
        }
    }

    private boolean checkBot(Player player) {
        return switch (mode.get()) {
            case TabList -> mc.getConnection() != null && mc.getConnection().getPlayerInfo(player.getUUID()) == null;
            case ZeroPing -> EntityUtils.getPing(player) <= 0 && mc.getConnection() != null && mc.getConnection().getPlayerInfo(player.getUUID()) != null;
            case OfflineUUID -> {
                if (!(player instanceof RemotePlayer)) yield false;
                String name = player.getName().getString();
                if (name.contains("-")) yield false;
                UUID offlineUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
                yield !player.getUUID().equals(offlineUuid);
            }
            case Combined -> {
                boolean missingTab = mc.getConnection() != null && mc.getConnection().getPlayerInfo(player.getUUID()) == null;
                boolean invalidName = player.getName().getString().isBlank() || player.getName().getString().contains(" ");
                yield missingTab || invalidName;
            }
        };
    }

    public static boolean isBot(Entity entity) {
        if (!(entity instanceof Player player)) return false;
        AntiBot module = Modules.get().get(AntiBot.class);
        if (module == null || !module.isActive()) return false;
        return module.bots.contains(player.getUUID());
    }

    @Override
    public String getInfoString() {
        return String.valueOf(bots.size());
    }

    public enum Mode {
        TabList,
        ZeroPing,
        OfflineUUID,
        Combined
    }
}
