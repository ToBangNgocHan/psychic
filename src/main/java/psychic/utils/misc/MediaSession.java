/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's MediaSession / NowPlaying (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.utils.misc;

import psychic.utils.network.MeteorExecutor;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight, non-blocking OS media session reader for NowPlayingHud.
 * Supports Linux (playerctl / MPRIS), macOS (osascript Spotify/Music), and Windows (Spotify window title).
 */
public final class MediaSession {
    public record Snapshot(boolean active, boolean playing, String title, String artist, long positionMs, long durationMs, long sampledAtMs) {
        public static final Snapshot NONE = new Snapshot(false, false, "", "", 0L, 0L, 0L);

        public double progressAt(long nowMs) {
            if (durationMs <= 0L) return 0.0;
            long elapsed = playing ? Math.max(0L, nowMs - sampledAtMs) : 0L;
            return Math.clamp((double) (positionMs + elapsed) / durationMs, 0.0, 1.0);
        }
    }

    private static final long POLL_INTERVAL_MS = 2_000L;
    private static final AtomicBoolean POLLING = new AtomicBoolean(false);
    private static volatile Snapshot current = Snapshot.NONE;
    private static volatile long lastPollMs;

    private MediaSession() {
    }

    public static Snapshot get() {
        long now = System.currentTimeMillis();
        if (now - lastPollMs >= POLL_INTERVAL_MS && POLLING.compareAndSet(false, true)) {
            lastPollMs = now;
            MeteorExecutor.execute(() -> {
                try {
                    current = queryOs();
                } catch (Exception _) {
                    current = Snapshot.NONE;
                } finally {
                    POLLING.set(false);
                }
            });
        }
        return current;
    }

    private static Snapshot queryOs() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux")) return queryLinux();
        if (os.contains("mac")) return queryMac();
        if (os.contains("win")) return queryWindows();
        return Snapshot.NONE;
    }

    private static Snapshot queryLinux() {
        String out = runCommand(List.of(
            "playerctl", "metadata", "--format",
            "{{status}}\t{{title}}\t{{artist}}\t{{position}}\t{{mpris:length}}"
        ));
        if (out == null || out.isBlank()) return Snapshot.NONE;

        String[] parts = out.split("\t", -1);
        if (parts.length < 3) return Snapshot.NONE;

        String status = parts[0].trim();
        String title = parts[1].trim();
        String artist = parts[2].trim();
        if (title.isEmpty()) return Snapshot.NONE;

        long posUs = parts.length >= 4 ? parseLongSafe(parts[3]) : 0L;
        long lenUs = parts.length >= 5 ? parseLongSafe(parts[4]) : 0L;
        boolean playing = status.equalsIgnoreCase("Playing");
        return new Snapshot(true, playing, title, artist, posUs / 1000L, lenUs / 1000L, System.currentTimeMillis());
    }

    private static Snapshot queryMac() {
        String script = """
            if application "Spotify" is running then
                tell application "Spotify"
                    set st to player state as string
                    set t to name of current track
                    set a to artist of current track
                    set p to (player position * 1000) as integer
                    set d to duration of current track
                    return st & tab & t & tab & a & tab & p & tab & d
                end tell
            end if
            """;
        String out = runCommand(List.of("osascript", "-e", script));
        if (out == null || out.isBlank()) return Snapshot.NONE;

        String[] parts = out.split("\t", -1);
        if (parts.length < 3 || parts[1].isBlank()) return Snapshot.NONE;

        boolean playing = parts[0].trim().equalsIgnoreCase("playing");
        long posMs = parts.length >= 4 ? parseLongSafe(parts[3]) : 0L;
        long durMs = parts.length >= 5 ? parseLongSafe(parts[4]) : 0L;
        return new Snapshot(true, playing, parts[1].trim(), parts[2].trim(), posMs, durMs, System.currentTimeMillis());
    }

    private static Snapshot queryWindows() {
        String cmd = "Get-Process spotify -ErrorAction SilentlyContinue | Where-Object {$_.MainWindowTitle -ne ''} | Select-Object -First 1 -ExpandProperty MainWindowTitle";
        String out = runCommand(List.of("powershell", "-NoProfile", "-NonInteractive", "-Command", cmd));
        if (out == null || out.isBlank()) return Snapshot.NONE;

        String titleLine = out.trim();
        if (titleLine.equalsIgnoreCase("Spotify") || titleLine.equalsIgnoreCase("Spotify Free") || titleLine.equalsIgnoreCase("Spotify Premium")) {
            return new Snapshot(true, false, "Paused", "Spotify", 0L, 0L, System.currentTimeMillis());
        }

        int sep = titleLine.indexOf(" - ");
        if (sep > 0) {
            String artist = titleLine.substring(0, sep).trim();
            String track = titleLine.substring(sep + 3).trim();
            return new Snapshot(true, true, track, artist, 0L, 0L, System.currentTimeMillis());
        }
        return new Snapshot(true, true, titleLine, "Spotify", 0L, 0L, System.currentTimeMillis());
    }

    private static String runCommand(List<String> args) {
        Process process = null;
        try {
            process = new ProcessBuilder(args).redirectErrorStream(false).start();
            if (!process.waitFor(1200, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return null;
            }
            if (process.exitValue() != 0) return null;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                return reader.readLine();
            }
        } catch (Exception _) {
            return null;
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
        }
    }

    private static long parseLongSafe(String raw) {
        if (raw == null || raw.isBlank()) return 0L;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException _) {
            return 0L;
        }
    }
}
