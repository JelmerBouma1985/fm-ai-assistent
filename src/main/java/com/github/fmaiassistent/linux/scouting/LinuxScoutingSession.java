package com.github.fmaiassistent.linux.scouting;

import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.linux.LinuxProcessReader;
import com.github.fmaiassistent.memory.ScoutingReportLayout;
import com.github.fmaiassistent.scouting.ScoutingSession;
import com.github.fmaiassistent.windows.scouting.ScoutingBridgeImage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** A bounded binary channel to Win32 in the same Wine server as FM.
 * The helper and its RX/RW allocations are reused for the lifetime of FM.
 * Any uncertain completion leaves a poisoned entry until that FM process exits. */
public final class LinuxScoutingSession implements ScoutingSession {
    private static final Map<Identity, Bridge> BRIDGES = new HashMap<>();
    private static Path helper;
    private final Bridge bridge;

    public LinuxScoutingSession(int pid) throws IOException {
        ProcessHandle process = ProcessHandle.of(pid).orElseThrow(() -> new IOException("FM is no longer running"));
        Identity identity = new Identity(pid, process.info().startInstant()
                .orElseThrow(() -> new IOException("Cannot verify FM's process identity")));
        synchronized (BRIDGES) {
            var iterator = BRIDGES.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (!entry.getValue().game.isAlive()
                        || entry.getKey().pid() == pid && !entry.getKey().equals(identity)) {
                    entry.getValue().stop();
                    iterator.remove();
                }
            }
            Bridge existing = BRIDGES.get(identity);
            if (existing == null) {
                try (var reader = new LinuxProcessReader(pid)) {
                    long base = FmOffsets.findGamePluginBase(reader);
                    ScoutingReportLayout layout = ScoutingReportLayout.forModule(FmOffsets.moduleProfile(reader, base));
                    existing = new Bridge(process, ProtonEnvironment.detect(pid).command(helper()).start(), base, layout);
                    // Retain failed initializations too: never repeatedly allocate in a live process.
                    BRIDGES.put(identity, existing);
                    existing.initialize();
                }
            }
            existing.check();
            bridge = existing;
        }
    }

    @Override public long base() { return bridge.base; }
    @Override public ScoutingReportLayout layout() { return bridge.layout; }

    @Override public long[] execute(long[] state) throws IOException {
        synchronized (bridge) {
            bridge.check();
            if (state.length != 85 || state[10] != bridge.base) throw new IOException("Invalid scouting control state");
            long[] input = state.clone();
            input[7] = new SecureRandom().nextLong();
            return bridge.exchange(() -> {
                bridge.write(encode(input));
                bridge.status();
                return decode(bridge.read(85 * 8));
            });
        }
    }

    @Override public void close() { /* Reused until FM exits, like the Windows transport. */ }

    private static synchronized Path helper() throws IOException {
        if (helper != null) return helper;
        Properties properties = new Properties();
        try (var input = LinuxScoutingSession.class.getResourceAsStream("/native/scouting/proton-transport.properties")) {
            if (input == null) throw new IOException("The Proton scouting transport resource is missing");
            byte[] data = input.readNBytes(600_001);
            if (data.length > 600_000) throw new IOException("The Proton scouting transport exceeds its size limit");
            properties.load(new ByteArrayInputStream(data));
        }
        byte[] image;
        try {
            image = HexFormat.of().parseHex(properties.getProperty("image", ""));
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image));
            if (image.length < 100 || image.length > 262_144 || image[0] != 'M' || image[1] != 'Z'
                    || !hash.equals(properties.getProperty("imageSha256"))) {
                throw new IOException("The Proton scouting transport failed verification");
            }
        } catch (IllegalArgumentException failure) { throw new IOException("Invalid Proton scouting transport", failure); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        Path directory = Files.createTempDirectory("fm-scouting-");
        directory.toFile().deleteOnExit();
        Path binary = directory.resolve("proton-transport.exe");
        Files.write(binary, image);
        binary.toFile().deleteOnExit();
        helper = binary;
        return binary;
    }

    static byte[] encode(long[] state) {
        ByteBuffer bytes = ByteBuffer.allocate(state.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        for (long value : state) bytes.putLong(value);
        return bytes.array();
    }

    static long[] decode(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        long[] values = new long[bytes.length / 8];
        for (int i = 0; i < values.length; i++) values[i] = buffer.getLong();
        return values;
    }

    private record Identity(int pid, Instant started) { }

    private static final class RejectedBeforeDispatch extends IOException {
        RejectedBeforeDispatch(String message) { super(message); }
    }

    static final class Bridge {
        final ProcessHandle game;
        final Process process;
        final long base;
        final ScoutingReportLayout layout;
        final ExecutorService io = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("proton-scouting-io").factory());
        boolean poisoned;

        Bridge(ProcessHandle game, Process process, long base, ScoutingReportLayout layout) {
            this.game = game; this.process = process; this.base = base; this.layout = layout;
        }

        void initialize() throws IOException {
            exchange(() -> {
                ScoutingBridgeImage image = ScoutingBridgeImage.load();
                write(encode(new long[]{base, image.size(), image.offset("bridge_install"), image.offset("bridge_uninstall")}));
                status();
                long[] addresses = decode(read(24));
                if (addresses[0] != base || addresses[1] <= 0 || addresses[2] <= 0) {
                    throw new IOException("The Proton helper connected to a different FM process");
                }
                write(image.relocate(addresses[1], addresses[2]));
                status();
                return null;
            });
        }

        void check() throws IOException {
            if (poisoned || !process.isAlive() || !game.isAlive()) {
                throw new IOException("The Proton scouting session stopped or has uncertain completion; restart FM before scouting again");
            }
        }

        <T> T exchange(Callable<T> action) throws IOException {
            check();
            var pending = io.submit(action);
            try {
                return pending.get(25, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw poison("Proton scouting was interrupted; restart FM before retrying", failure);
            } catch (TimeoutException failure) {
                throw poison("FM did not complete the Proton scouting request; restart FM before retrying", failure);
            } catch (ExecutionException failure) {
                if (failure.getCause() instanceof RejectedBeforeDispatch rejected) throw rejected;
                throw poison("Proton scouting failed: " + failure.getCause().getMessage(), failure.getCause());
            }
        }

        IOException poison(String message, Throwable failure) {
            poisoned = true;
            stop();
            return new IOException(message, failure);
        }

        void stop() { process.destroyForcibly(); io.shutdownNow(); }

        byte[] read(int size) throws IOException {
            byte[] data = process.getInputStream().readNBytes(size);
            if (data.length != size) throw new IOException("The Proton scouting helper closed its connection");
            return data;
        }

        void write(byte[] bytes) throws IOException {
            process.getOutputStream().write(bytes);
            process.getOutputStream().flush();
        }

        void status() throws IOException {
            long[] status = decode(read(16));
            if (status[0] != 0) {
                String detail = switch ((int) status[0]) {
                    case 2 -> "FM was not uniquely identified in its Wine prefix";
                    case 3 -> "FM could not be opened for scouting";
                    case 4 -> "FM's Wine API modules could not be resolved";
                    case 10 -> "FM has no visible game window";
                    case 11 -> "FM's scouting control page could not be read";
                    case 12 -> "FM is busy; wait until it responds";
                    case 13 -> "FM's scouting control page could not be written";
                    case 15 -> "FM did not complete the window callback";
                    case 16 -> "FM's window handler restoration could not be verified";
                    case 17 -> "FM rejected the scouting transaction";
                    default -> "Transport operation " + status[0] + " failed";
                };
                if (status[0] >= 10 && status[0] <= 13) {
                    throw new RejectedBeforeDispatch(detail + " (Wine error " + status[1] + "); retry once FM is responsive");
                }
                throw new IOException(detail + " (Wine error " + status[1] + "); restart FM before retrying");
            }
        }
    }
}
