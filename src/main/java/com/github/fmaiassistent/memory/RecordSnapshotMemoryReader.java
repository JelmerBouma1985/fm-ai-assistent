package com.github.fmaiassistent.memory;

import java.io.IOException;
import java.util.List;

/** One bounded payload window. Identity checks must use the caller's original reader. */
public final class RecordSnapshotMemoryReader implements ProcessMemoryReader {
    private static final int MAX_BYTES = 4096;
    private static final int MAX_READ_BYTES = 8 * 1024 * 1024;
    private final ProcessMemoryReader source;
    private final long start;
    private final byte[] bytes;

    public RecordSnapshotMemoryReader(ProcessMemoryReader source, long start, int length) throws IOException {
        this.source = java.util.Objects.requireNonNull(source);
        this.start = start;
        byte[] captured = null;
        if (length > 0 && length <= MAX_BYTES && start >= 0 && start <= MAX_USER_ADDRESS - length + 1) {
            try {
                captured = source.readBytes(start, length);
                if (captured == null || captured.length != length) captured = null;
            } catch (IOException | RuntimeException unavailable) {
                if (Thread.currentThread().isInterrupted() || unavailable instanceof java.util.concurrent.CancellationException)
                    throw unavailable;
                // Sparse fixtures and boundary records still get their original narrow-read behavior.
            }
        }
        bytes = captured;
    }

    @Override public int pid() { return source.pid(); }
    @Override public Platform platform() { return source.platform(); }
    @Override public List<MemoryRegion> maps() throws IOException { return source.maps(); }
    @Override public byte[] readBytes(long address, int length) throws IOException {
        if (length < 0) throw new IllegalArgumentException("Negative read length");
        if (length > MAX_READ_BYTES) throw new IOException("Record read exceeds size bounds");
        if (address < 0 || address > MAX_USER_ADDRESS || address > MAX_USER_ADDRESS - length + 1)
            throw new IllegalArgumentException("Invalid process-memory read bounds");
        byte[] result = new byte[length];
        readInto(address, result, 0, length);
        return result;
    }
    @Override public void readInto(long address, byte[] target, int offset, int length) throws IOException {
        ProcessMemoryReader.validateRead(address, target, offset, length);
        if (bytes != null && address >= start && address - start <= bytes.length
                && length <= bytes.length - (address - start)) {
            System.arraycopy(bytes, (int) (address - start), target, offset, length);
        } else source.readInto(address, target, offset, length);
    }
    @Override public void close() { /* The caller owns the underlying process handle. */ }
}
