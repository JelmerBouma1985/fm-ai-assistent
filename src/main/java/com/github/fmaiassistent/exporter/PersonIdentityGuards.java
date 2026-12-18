package com.github.fmaiassistent.exporter;

import com.github.fmaiassistent.memory.PersonIdentityLayout;
import com.github.fmaiassistent.memory.ProcessMemoryReader;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Private to one capture phase. Always read identity directly from the source. */
final class PersonIdentityGuards {
    private final long[] addresses;
    private final byte[] prefixes;
    private final int width;

    PersonIdentityGuards(ProcessMemoryReader reader, List<Map<String, Object>> rows, String label) throws IOException {
        var layout = PersonIdentityLayout.current();
        addresses = new long[rows.size()];
        width = layout.prefixBytes();
        prefixes = new byte[Math.multiplyExact(rows.size(), width)];
        int i = 0;
        for (var row : rows) {
            if (Thread.currentThread().isInterrupted()) throw new IOException(label + " interrupted");
            Object address = row.get(row.containsKey("record") ? "record" : "record_address");
            addresses[i] = address instanceof Number number ? number.longValue() : Long.decode(String.valueOf(address));
            Object rawIndex = row.get(row.containsKey("index") ? "index" : "staff_index");
            if (!(rawIndex instanceof Number index) || !(row.get("unique_id") instanceof Number uid))
                throw new PlayerSnapshotValidator.PersonIdentityChangedException(label + " identity is absent");
            byte[] prefix = reader.readBytes(addresses[i], width);
            if (PlayerSnapshotValidator.validatePersonIdentity(index.intValue(), prefix, layout) != uid.longValue())
                throw new PlayerSnapshotValidator.PersonIdentityChangedException(label + " identity changed before capture");
            System.arraycopy(prefix, 0, prefixes, i * width, width);
            i++;
        }
    }

    void verify(ProcessMemoryReader reader, String message) throws IOException {
        int offset = 0;
        for (long address : addresses) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Identity verification interrupted");
            byte[] prefix = reader.readBytes(address, width);
            if (!Arrays.equals(prefixes, offset, offset + width, prefix, 0, prefix.length))
                throw new PlayerSnapshotValidator.PersonIdentityChangedException(message);
            offset += width;
        }
    }
}
