package com.github.fmaiassistent.linux.scouting;

import com.github.fmaiassistent.memory.ScoutingReportLayout;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class LinuxScoutingSessionTest {
    @Test
    void trackedHelperMatchesSourceAndExecutableImage() throws Exception {
        var properties = new Properties();
        try (var input = getClass().getResourceAsStream("/native/scouting/proton-transport.properties")) {
            byte[] data = input.readNBytes(600_001);
            assertThat(data.length).isLessThanOrEqualTo(600_000);
            properties.load(new ByteArrayInputStream(data));
        }
        byte[] source;
        try (var input = Files.newInputStream(Path.of("src/main/native/scouting/proton_transport.c"))) {
            source = input.readNBytes(65_537);
        }
        assertThat(source.length).isLessThanOrEqualTo(65_536);
        assertThat(properties.getProperty("sourceSha256")).isEqualTo(hash(new String(source, StandardCharsets.UTF_8)
                .replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8)));
        byte[] image = HexFormat.of().parseHex(properties.getProperty("image"));
        assertThat(image.length).isBetween(100, 262_144);
        assertThat(image[0]).isEqualTo((byte) 'M');
        assertThat(image[1]).isEqualTo((byte) 'Z');
        assertThat(properties.getProperty("imageSha256")).isEqualTo(hash(image));
    }

    @Test
    void binaryProtocolPreservesHighPointersAndSignedCookies() {
        long[] values = {0, 0x6FFF_DCEF_0000L, -1, Long.MIN_VALUE, Long.MAX_VALUE};
        assertThat(LinuxScoutingSession.decode(LinuxScoutingSession.encode(values))).containsExactly(values);
    }

    @Test
    void closedPipePoisonsSessionAndPreventsRedispatch() throws Exception {
        var process = process(new byte[0]);
        var bridge = bridge(process);
        assertThatThrownBy(() -> bridge.exchange(() -> bridge.read(680)))
                .isInstanceOf(IOException.class).hasMessageContaining("closed its connection");
        verify(process).destroyForcibly();
        assertThatThrownBy(bridge::check).isInstanceOf(IOException.class).hasMessageContaining("restart FM");
        assertThat(bridge.poisoned).isTrue();
    }

    @Test
    void nativeTimeoutOrHandlerFailurePreventsAnySubsequentRequest() throws Exception {
        var process = process(LinuxScoutingSession.encode(new long[]{16, 5}));
        var bridge = bridge(process);
        assertThatThrownBy(() -> bridge.exchange(() -> { bridge.status(); return null; }))
                .isInstanceOf(IOException.class).hasMessageContaining("restoration could not be verified");
        verify(process).destroyForcibly();
        assertThatThrownBy(() -> bridge.exchange(() -> { throw new AssertionError("Must not redispatch"); }))
                .isInstanceOf(IOException.class).hasMessageContaining("restart FM");
    }

    @Test
    void busyGameCanRetryBecauseNoCallbackWasDispatched() throws Exception {
        var process = process(LinuxScoutingSession.encode(new long[]{12, 1460, 0, 0}));
        var bridge = bridge(process);
        try {
            assertThatThrownBy(() -> bridge.exchange(() -> { bridge.status(); return null; }))
                    .isInstanceOf(IOException.class).hasMessageContaining("FM is busy");
            bridge.exchange(() -> { bridge.status(); return null; });
            verify(process, never()).destroyForcibly();
            assertThat(bridge.poisoned).isFalse();
        } finally { bridge.stop(); }
    }

    @Test
    void successfulExchangeKeepsHelperAvailableForNextPlayer() throws Exception {
        var process = process(LinuxScoutingSession.encode(new long[]{0, 0, 0, 0}));
        var bridge = bridge(process);
        try {
            for (int i = 0; i < 2; i++) {
                bridge.exchange(() -> { bridge.status(); return null; });
            }
            bridge.check();
            verify(process, never()).destroyForcibly();
            assertThat(bridge.poisoned).isFalse();
        } finally { bridge.stop(); }
    }

    private Process process(byte[] output) {
        var process = mock(Process.class);
        when(process.isAlive()).thenReturn(true);
        when(process.getInputStream()).thenReturn(new ByteArrayInputStream(output));
        when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        return process;
    }

    private LinuxScoutingSession.Bridge bridge(Process process) {
        var game = mock(ProcessHandle.class);
        when(game.isAlive()).thenReturn(true);
        return new LinuxScoutingSession.Bridge(game, process, 0x6FFF_DCEF_0000L, ScoutingReportLayout.current());
    }

    private String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
