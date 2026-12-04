package com.github.fmaiassistent.memory;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.assertj.core.api.Assertions.*;

class RecordSnapshotMemoryReaderTest {
    @org.junit.jupiter.api.Test
    void cancellationAndInterruptedReadsDoNotBecomeFallbacks() {
        var cancelled = new Memory(ProcessMemoryReader.Platform.LINUX) {
            @Override public byte[] readBytes(long address, int size) {
                throw new java.util.concurrent.CancellationException("Cancelled");
            }
        };
        assertThatThrownBy(() -> new RecordSnapshotMemoryReader(cancelled, 0x1000, 32))
                .isInstanceOf(java.util.concurrent.CancellationException.class);
        var interrupted = new Memory(ProcessMemoryReader.Platform.LINUX); interrupted.sparse = true;
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> new RecordSnapshotMemoryReader(interrupted, 0x1000, 32))
                    .isInstanceOf(IOException.class);
        } finally {
            Thread.interrupted();
        }
    }

    @ParameterizedTest
    @EnumSource(value = ProcessMemoryReader.Platform.class, names = {"WINDOWS", "LINUX"})
    void reusesPayloadButLeavesSourceAndOutsideGuardsFresh(ProcessMemoryReader.Platform platform) throws Exception {
        var source = new Memory(platform);
        try (var record = new RecordSnapshotMemoryReader(source, 0x1000, 32)) {
            assertThat(record.platform()).isEqualTo(platform);
            assertThat(record.readU8(0x1000)).isEqualTo(1);
            assertThat(record.readU16(0x1001)).isEqualTo(0x0101);
            assertThat(source.calls).isEqualTo(1);
            source.value = 2;
            assertThat(record.readU8(0x1000)).isEqualTo(1);
            assertThat(source.readU8(0x1000)).isEqualTo(2);
            assertThat(record.readU8(0x2000)).isEqualTo(2);
            assertThat(source.calls).isEqualTo(3);
        }
        assertThat(source.closed).isFalse();
        try (var next = new RecordSnapshotMemoryReader(source, 0x1000, 32)) {
            assertThat(next.readU8(0x1000)).isEqualTo(2);
        }
    }

    @ParameterizedTest
    @EnumSource(value = ProcessMemoryReader.Platform.class, names = {"WINDOWS", "LINUX"})
    void inaccessibleSurroundingsAndOversizedWindowsDoNotBreakValidNarrowReads(ProcessMemoryReader.Platform platform) throws Exception {
        var source = new Memory(platform); source.sparse = true;
        try (var record = new RecordSnapshotMemoryReader(source, 0x1000, 32)) {
            assertThat(record.readU16(0x1000)).isEqualTo(0x0101);
            assertThat(source.calls).isEqualTo(2);
            assertThatThrownBy(() -> record.readBytes(ProcessMemoryReader.MAX_USER_ADDRESS, 2)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> record.readBytes(0, Integer.MAX_VALUE)).isInstanceOf(IOException.class);
        }
        int previous = source.calls;
        try (var record = new RecordSnapshotMemoryReader(source, 0x1000, Integer.MAX_VALUE)) {
            assertThat(source.calls).isEqualTo(previous);
            assertThat(record.readU8(0x1000)).isEqualTo(1);
        }
    }

    private static class Memory implements ProcessMemoryReader {
        final Platform platform; int calls, value = 1; boolean sparse, closed;
        Memory(Platform platform) { this.platform = platform; }
        public Platform platform() { return platform; }
        public int pid() { return 1; }
        public List<MemoryRegion> maps() { return List.of(); }
        public byte[] readBytes(long address, int size) throws IOException {
            calls++;
            if (sparse && size > 8) throw new IOException("Unmapped surrounding bytes");
            byte[] data = new byte[size]; java.util.Arrays.fill(data, (byte) value); return data;
        }
        public void close() { closed = true; }
    }
}
