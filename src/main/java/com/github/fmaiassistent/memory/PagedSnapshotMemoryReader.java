package com.github.fmaiassistent.memory;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;

/** Bounded, single-phase read cache. Closing it leaves the caller-owned reader open. */
public final class PagedSnapshotMemoryReader implements ProcessMemoryReader {
    private static final int PAGE_BYTES = 4096;
    private static final int MAX_READ_BYTES = 8 * 1024 * 1024;
    private final ProcessMemoryReader delegate;
    private final LinkedHashMap<PageKey, byte[]> pages;
    private final int maximumPages;
    private final PageKey lookup = new PageKey();
    private byte[] spare;

    // The lookup key never enters the map. A stored key can be reused only after eviction.
    private static final class PageKey {
        private long number;
        @Override public int hashCode() { return Long.hashCode(number); }
        @Override public boolean equals(Object other) {
            return other instanceof PageKey key && key.number == number;
        }
    }

    private boolean closed;

    public PagedSnapshotMemoryReader(ProcessMemoryReader delegate, int maximumPages) {
        if (maximumPages < 1 || maximumPages > 16_384) throw new IllegalArgumentException("Invalid snapshot page cap");
        this.delegate = java.util.Objects.requireNonNull(delegate);
        this.maximumPages = maximumPages;
        this.pages = new LinkedHashMap<>(16, .75f, true);
    }

    private byte[] page(long address) throws IOException {
        lookup.number = address / PAGE_BYTES;
        byte[] cached = pages.get(lookup);
        if (cached != null) return cached;

        // A failed full-page read must not evict a valid page or expose a partial read.
        if (spare == null) spare = new byte[PAGE_BYTES];
        delegate.readInto(address, spare, 0, PAGE_BYTES);
        byte[] loaded = spare;
        PageKey key;
        if (pages.size() == maximumPages) {
            var oldest = pages.pollFirstEntry();
            key = oldest.getKey();
            spare = oldest.getValue();
        } else {
            key = new PageKey();
            spare = null;
        }
        key.number = lookup.number;
        pages.put(key, loaded);
        return loaded;
    }

    @Override public int pid() { return delegate.pid(); }
    @Override public Platform platform() { return delegate.platform(); }
    @Override public List<MemoryRegion> maps() throws IOException { return delegate.maps(); }

    @Override public byte[] readBytes(long address, int size) throws IOException {
        check(address, size);
        byte[] result = new byte[size];
        readInto(address, result, 0, size);
        return result;
    }

    @Override public void readInto(long address, byte[] target, int offset, int length) throws IOException {
        check(address, length);
        ProcessMemoryReader.validateRead(address, target, offset, length);
        for (int copied = 0; copied < length;) {
            long current = address + copied;
            long page = current & -((long) PAGE_BYTES);
            int inPage = (int) (current - page);
            int chunk = Math.min(PAGE_BYTES - inPage, length - copied);
            byte[] bytes;
            try {
                bytes = page(page);
            } catch (IOException exception) {
                // A narrow read can still succeed beside an inaccessible page.
                delegate.readInto(current, target, offset + copied, chunk);
                copied += chunk;
                continue;
            }
            System.arraycopy(bytes, inPage, target, offset + copied, chunk);
            copied += chunk;
        }
    }

    private void check(long address, int size) throws IOException {
        if (closed) throw new IOException("Snapshot reader is closed");
        if (size < 0 || size > MAX_READ_BYTES || address < 0 || address > MAX_USER_ADDRESS
                || address > MAX_USER_ADDRESS - size + 1)
            throw new IOException("Snapshot read exceeds address or size bounds");
    }

    @Override public void close() {
        pages.clear();
        spare = null;
        closed = true;
    }
}
