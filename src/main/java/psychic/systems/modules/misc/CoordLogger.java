/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's CoordLogger module.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import psychic.events.packets.PacketEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.network.WebhookService;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.NotificationManager;

import java.util.LinkedHashMap;
import java.util.Map;

public class CoordLogger extends Module {
    private static final int EVENT_WITHER_SPAWN = 1023;
    private static final int EVENT_ENDER_DRAGON_DEATH = 1028;
    private static final int EVENT_END_PORTAL_OPEN = 1038;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> withers = sgGeneral.add(new BoolSetting.Builder()
        .name("withers")
        .description("Logs global Wither spawn coordinates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> endPortals = sgGeneral.add(new BoolSetting.Builder()
        .name("end-portals")
        .description("Logs global End Portal activation coordinates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> enderDragons = sgGeneral.add(new BoolSetting.Builder()
        .name("ender-dragon")
        .description("Logs global Ender Dragon death coordinates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> otherGlobal = sgGeneral.add(new BoolSetting.Builder()
        .name("other-global-events")
        .description("Logs any other global world sound/event packets.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> discordWebhook = sgGeneral.add(new BoolSetting.Builder()
        .name("discord-webhook")
        .description("Also forwards logged global event coordinates to your configured Discord webhook.")
        .defaultValue(false)
        .build()
    );

    public CoordLogger() {
        super(Categories.Misc, "coord-logger", "Logs world coordinates of global server events such as Wither spawns and End Portal openings.", "sound-coords");
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundLevelEventPacket packet)) return;
        if (!packet.isGlobalEvent()) return;

        int type = packet.getType();
        String label = null;
        int color = 0x875FFF;

        if (type == EVENT_WITHER_SPAWN && withers.get()) {
            label = "Wither Spawned";
            color = 0x555555;
        } else if (type == EVENT_END_PORTAL_OPEN && endPortals.get()) {
            label = "End Portal Opened";
            color = 0x33D1B8;
        } else if (type == EVENT_ENDER_DRAGON_DEATH && enderDragons.get()) {
            label = "Ender Dragon Defeated";
            color = 0xB84DFF;
        } else if (otherGlobal.get()) {
            label = "Global Event #" + type;
        }

        if (label == null) return;

        BlockPos pos = packet.getPos();
        String coords = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        String dim = mc.level != null ? PlayerUtils.getDimension().name() : "Unknown";

        info("(highlight)%s(default) at (highlight)%s(default) [%s]", label, coords, dim);
        NotificationManager.post("CoordLogger", label + " @ " + coords, NotificationManager.Type.INFO, 4000L);

        if (discordWebhook.get()) {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("Event", label);
            fields.put("Coordinates", coords);
            fields.put("Dimension", dim);
            WebhookService.sendEmbed("CoordLogger Alert", label + " detected.", color, fields);
        }
    }
}
