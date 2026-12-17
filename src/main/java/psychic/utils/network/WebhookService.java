/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's WebhookService (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.utils.network;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import psychic.Psychic;
import psychic.systems.config.Config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Non-blocking, rate-limited Discord webhook embed sender for alert modules
 * such as StashFinder and Notifier.
 */
public final class WebhookService {
    private static final long MIN_INTERVAL_MS = 1500L;
    private static final AtomicLong LAST_SENT_MS = new AtomicLong();
    private static final Gson GSON = new Gson();

    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(6))
        .executor(Executors.newVirtualThreadPerTaskExecutor())
        .build();

    private WebhookService() {
    }

    public static boolean isConfigured() {
        Config cfg = Config.get();
        if (cfg == null || !cfg.webhookEnabled.get()) return false;
        String url = cfg.webhookUrl.get();
        return url != null && (url.startsWith("https://discord.com/api/webhooks/") || url.startsWith("https://discordapp.com/api/webhooks/"));
    }

    public static void sendEmbed(String title, String description, int accentRgb, Map<String, String> fields) {
        if (!isConfigured()) return;

        long now = System.currentTimeMillis();
        long prev = LAST_SENT_MS.get();
        if (now - prev < MIN_INTERVAL_MS || !LAST_SENT_MS.compareAndSet(prev, now)) {
            return;
        }

        String url = Config.get().webhookUrl.get().trim();
        JsonObject payload = buildPayload(title, description, accentRgb, fields);
        String body = GSON.toJson(payload);

        MeteorExecutor.execute(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "Psychic/" + Psychic.VERSION)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

                HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 400) {
                    Psychic.LOG.warn("Webhook returned HTTP {}", response.statusCode());
                }
            } catch (Exception e) {
                Psychic.LOG.warn("Failed to send Discord webhook alert: {}", e.getMessage());
            }
        });
    }

    private static JsonObject buildPayload(String title, String description, int accentRgb, Map<String, String> fields) {
        JsonObject embed = new JsonObject();
        embed.addProperty("title", title);
        embed.addProperty("description", description);
        embed.addProperty("color", accentRgb & 0xFFFFFF);
        embed.addProperty("timestamp", Instant.now().toString());

        if (fields != null && !fields.isEmpty()) {
            JsonArray fieldArr = new JsonArray();
            for (Map.Entry<String, String> entry : fields.entrySet()) {
                JsonObject f = new JsonObject();
                f.addProperty("name", entry.getKey());
                f.addProperty("value", entry.getValue());
                f.addProperty("inline", true);
                fieldArr.add(f);
            }
            embed.add("fields", fieldArr);
        }

        JsonObject footer = new JsonObject();
        footer.addProperty("text", "Psychic " + Psychic.VERSION);
        embed.add("footer", footer);

        JsonArray embeds = new JsonArray();
        embeds.add(embed);

        JsonObject root = new JsonObject();
        root.addProperty("username", "Psychic Alerts");
        root.add("embeds", embeds);
        return root;
    }
}
