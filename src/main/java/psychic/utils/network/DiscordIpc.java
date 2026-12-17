/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's DiscordIpc (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.utils.network;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Zero-dependency Discord Rich Presence IPC client supporting Unix domain sockets (Linux/macOS)
 * and named pipes (Windows).
 */
public final class DiscordIpc implements Closeable {
    private static final int OP_HANDSHAKE = 0;
    private static final int OP_FRAME = 1;
    private static final int OP_CLOSE = 2;
    private static final int OP_PING = 3;
    private static final int OP_PONG = 4;

    private static final Gson GSON = new Gson();

    private final Transport transport;
    private volatile boolean closed;

    private DiscordIpc(Transport transport) {
        this.transport = transport;
    }

    public static DiscordIpc connect(String clientId) throws IOException {
        Transport transport = openTransport();
        DiscordIpc ipc = new DiscordIpc(transport);
        try {
            JsonObject handshake = new JsonObject();
            handshake.addProperty("v", 1);
            handshake.addProperty("client_id", clientId);
            ipc.writeFrame(OP_HANDSHAKE, handshake);
            ipc.readFrame(); // READY response
            return ipc;
        } catch (IOException e) {
            ipc.close();
            throw e;
        }
    }

    public synchronized void setActivity(JsonObject activity) throws IOException {
        if (closed) throw new IOException("Discord IPC is closed");

        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        if (activity != null) args.add("activity", activity);

        JsonObject frame = new JsonObject();
        frame.addProperty("cmd", "SET_ACTIVITY");
        frame.add("args", args);
        frame.addProperty("nonce", UUID.randomUUID().toString());

        writeFrame(OP_FRAME, frame);
    }

    public synchronized void clearActivity() throws IOException {
        setActivity(null);
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        try {
            writeFrame(OP_CLOSE, new JsonObject());
        } catch (IOException _) {
            // Ignore close handshake errors
        }
        try {
            transport.close();
        } catch (IOException _) {
            // Ignore close errors
        }
    }

    private void writeFrame(int opcode, JsonObject payload) throws IOException {
        byte[] jsonBytes = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(8 + jsonBytes.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(opcode);
        buf.putInt(jsonBytes.length);
        buf.put(jsonBytes);
        buf.flip();
        transport.writeFully(buf);
    }

    private void readFrame() throws IOException {
        ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        transport.readFully(header);
        header.flip();
        int op = header.getInt();
        int len = header.getInt();
        if (len < 0 || len > 1_048_576) {
            throw new IOException("Invalid Discord IPC frame length: " + len);
        }
        ByteBuffer body = ByteBuffer.allocate(len);
        transport.readFully(body);
        if (op == OP_PING) {
            writeFrame(OP_PONG, new JsonObject());
        }
    }

    private static Transport openTransport() throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            IOException last = null;
            for (int i = 0; i < 10; i++) {
                try {
                    return new PipeTransport(new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw"));
                } catch (IOException e) {
                    last = e;
                }
            }
            throw last != null ? last : new IOException("Discord IPC pipe not found");
        }

        List<String> dirs = new ArrayList<>();
        for (String env : new String[]{"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
            String val = System.getenv(env);
            if (val != null && !val.isBlank()) dirs.add(val);
        }
        dirs.add("/tmp");

        IOException last = null;
        for (String dir : dirs) {
            for (int i = 0; i < 10; i++) {
                for (String sub : new String[]{"", "app/com.discordapp.Discord", "snap.discord"}) {
                    Path p = sub.isEmpty()
                        ? Path.of(dir, "discord-ipc-" + i)
                        : Path.of(dir, sub, "discord-ipc-" + i);
                    if (!Files.exists(p)) continue;
                    try {
                        SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
                        ch.connect(UnixDomainSocketAddress.of(p));
                        return new UnixTransport(ch);
                    } catch (IOException e) {
                        last = e;
                    }
                }
            }
        }
        throw last != null ? last : new IOException("Discord IPC socket not found");
    }

    private interface Transport extends Closeable {
        void writeFully(ByteBuffer buf) throws IOException;
        void readFully(ByteBuffer buf) throws IOException;
    }

    private record UnixTransport(SocketChannel channel) implements Transport {
        @Override
        public void writeFully(ByteBuffer buf) throws IOException {
            while (buf.hasRemaining()) channel.write(buf);
        }

        @Override
        public void readFully(ByteBuffer buf) throws IOException {
            while (buf.hasRemaining()) {
                int r = channel.read(buf);
                if (r < 0) throw new IOException("Discord IPC EOF");
            }
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }

    private record PipeTransport(RandomAccessFile pipe) implements Transport {
        @Override
        public void writeFully(ByteBuffer buf) throws IOException {
            byte[] arr = new byte[buf.remaining()];
            buf.get(arr);
            pipe.write(arr);
        }

        @Override
        public void readFully(ByteBuffer buf) throws IOException {
            byte[] arr = new byte[buf.remaining()];
            pipe.readFully(arr);
            buf.put(arr);
        }

        @Override
        public void close() throws IOException {
            pipe.close();
        }
    }
}
