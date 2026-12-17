/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's DiscordPresenceModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.misc;

import com.google.gson.JsonObject;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ServerData;
import psychic.Psychic;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.entity.CombatTracker;
import psychic.utils.network.DiscordIpc;
import psychic.utils.network.MeteorExecutor;
import psychic.utils.player.PlayerUtils;

public class DiscordPresence extends Module {
    private static final long UPDATE_INTERVAL_MS = 5_000L;
    private static final long RECONNECT_INTERVAL_MS = 15_000L;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<String> applicationId = sgGeneral.add(new StringSetting.Builder()
        .name("application-id")
        .description("Discord Application Client ID for Rich Presence.")
        .defaultValue("112233445566778899")
        .build()
    );

    private final Setting<String> detailsTemplate = sgGeneral.add(new StringSetting.Builder()
        .name("details")
        .description("Top line template. Placeholders: {server}, {dimension}, {modules}, {fps}, {health}, {kills}, {version}.")
        .defaultValue("Playing on {server}")
        .build()
    );

    private final Setting<String> stateTemplate = sgGeneral.add(new StringSetting.Builder()
        .name("state")
        .description("Second line template. Placeholders: {server}, {dimension}, {modules}, {fps}, {health}, {kills}, {version}.")
        .defaultValue("{dimension} • {modules} modules • {fps} FPS")
        .build()
    );

    private final Setting<Boolean> hideServerIp = sgGeneral.add(new BoolSetting.Builder()
        .name("hide-server-ip")
        .description("Replaces multiplayer server addresses with 'Multiplayer'.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> showElapsed = sgGeneral.add(new BoolSetting.Builder()
        .name("show-elapsed")
        .description("Displays session elapsed timer.")
        .defaultValue(true)
        .build()
    );

    private volatile DiscordIpc ipc;
    private volatile boolean busy;
    private long startEpochSec;
    private long lastUpdateMs;
    private long lastAttemptMs;

    public DiscordPresence() {
        super(Categories.Misc, "discord-rpc", "Displays live Psychic status via native Discord Rich Presence IPC.", "rpc");
    }

    @Override
    public void onActivate() {
        startEpochSec = System.currentTimeMillis() / 1000L;
        lastUpdateMs = 0L;
        lastAttemptMs = 0L;
    }

    @Override
    public void onDeactivate() {
        DiscordIpc current = ipc;
        ipc = null;
        if (current != null) {
            MeteorExecutor.execute(current::close);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (busy) return;
        long now = System.currentTimeMillis();

        if (ipc == null) {
            if (now - lastAttemptMs < RECONNECT_INTERVAL_MS) return;
            lastAttemptMs = now;
            String clientId = applicationId.get().trim();
            if (clientId.isEmpty()) return;

            busy = true;
            MeteorExecutor.execute(() -> {
                try {
                    DiscordIpc connected = DiscordIpc.connect(clientId);
                    if (isActive()) {
                        ipc = connected;
                        lastUpdateMs = 0L;
                    } else {
                        connected.close();
                    }
                } catch (Exception _) {
                    // Discord desktop app not running or IPC unavailable
                } finally {
                    busy = false;
                }
            });
            return;
        }

        if (now - lastUpdateMs < UPDATE_INTERVAL_MS) return;
        lastUpdateMs = now;

        String details = formatTemplate(detailsTemplate.get());
        String state = formatTemplate(stateTemplate.get());
        boolean elapsed = showElapsed.get();
        long startSec = startEpochSec;

        busy = true;
        MeteorExecutor.execute(() -> {
            DiscordIpc active = ipc;
            if (active == null) {
                busy = false;
                return;
            }
            try {
                JsonObject activity = new JsonObject();
                if (!details.isBlank()) activity.addProperty("details", details);
                if (!state.isBlank()) activity.addProperty("state", state);

                if (elapsed) {
                    JsonObject timestamps = new JsonObject();
                    timestamps.addProperty("start", startSec);
                    activity.add("timestamps", timestamps);
                }

                active.setActivity(activity);
            } catch (Exception _) {
                active.close();
                ipc = null;
                lastAttemptMs = System.currentTimeMillis();
            } finally {
                busy = false;
            }
        });
    }

    private String formatTemplate(String template) {
        if (template == null) return "";

        String server = "Main Menu";
        if (mc.level != null) {
            ServerData data = mc.getCurrentServer();
            if (data != null && data.ip != null && !data.ip.isBlank()) {
                server = hideServerIp.get() ? "Multiplayer" : data.ip;
            } else {
                server = "Singleplayer";
            }
        }

        String dim = mc.level != null ? PlayerUtils.getDimension().name() : "Menu";
        int activeMods = Modules.get() != null ? Modules.get().getActive().size() : 0;
        int fps = mc.getFps();
        String hp = mc.player != null ? String.format("%.0f", mc.player.getHealth()) : "0";
        int kills = CombatTracker.getKills();

        return template
            .replace("{server}", server)
            .replace("{dimension}", dim)
            .replace("{modules}", String.valueOf(activeMods))
            .replace("{fps}", String.valueOf(fps))
            .replace("{health}", hp)
            .replace("{kills}", String.valueOf(kills))
            .replace("{version}", Psychic.VERSION.toString());
    }
}
