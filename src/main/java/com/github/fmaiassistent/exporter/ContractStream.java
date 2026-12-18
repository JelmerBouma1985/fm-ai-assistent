package com.github.fmaiassistent.exporter;

import com.github.fmaiassistent.domain.ContractSnapshot;
import com.github.fmaiassistent.domain.FutureTransferSnapshot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Single producer on the people reader, single consumer on the snapshot transaction thread. */
public final class ContractStream {
    private static final int MAX_CONTRACTS = 2048;
    private static final int MAX_TERMS = 8192;
    private final ArrayBlockingQueue<List<Entry>> queue = new ArrayBlockingQueue<>(2);
    private final List<Entry> pending = new ArrayList<>(MAX_CONTRACTS);
    private int terms;
    private long players;
    private long staff;
    private long future;
    private boolean verified;

    public record Entry(long ownerId, boolean staff, String profile, ContractSnapshot contract,
                        FutureTransferSnapshot transfer) { }

    void add(Entry entry) throws IOException {
        pending.add(entry);
        terms += entry.contract().terms().size();
        if (entry.transfer() != null) future++;
        else if (entry.staff()) staff++;
        else players++;
        if (pending.size() >= MAX_CONTRACTS || terms >= MAX_TERMS) flush();
    }

    private void flush() throws IOException {
        if (pending.isEmpty()) return;
        try {
            queue.put(List.copyOf(pending));
            pending.clear();
            terms = 0;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Contract streaming interrupted", interrupted);
        }
    }

    void finish() throws IOException {
        flush();
        verified = true;
    }

    public List<Entry> poll() throws InterruptedException {
        return queue.poll(25, TimeUnit.MILLISECONDS);
    }

    public boolean hasBatches() { return !queue.isEmpty(); }

    // Read only after joining the reader. A failed optional capture discards all staged rows.
    public boolean ready() { return verified && players + staff + future > 0; }
    public long playerCount() { return verified ? players : 0; }
    public long staffCount() { return verified ? staff : 0; }
    public long futureCount() { return verified ? future : 0; }
}
