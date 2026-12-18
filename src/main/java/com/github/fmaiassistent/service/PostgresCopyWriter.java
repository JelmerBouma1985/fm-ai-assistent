package com.github.fmaiassistent.service;

import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

/** Bounded binary COPY on the caller's transaction/connection. Never commits or closes the connection. */
final class PostgresCopyWriter {
    private PostgresCopyWriter() { }

    @FunctionalInterface interface Rows { void write(Fields fields) throws IOException; }

    static boolean copy(Connection connection, String sql, int columns, Rows rows) throws SQLException {
        if (!connection.isWrapperFor(PGConnection.class)) return false;
        try (var transfer = new Transfer(connection.unwrap(PGConnection.class).getCopyAPI().copyIn(sql))) {
            var output = new DataOutputStream(new BufferedOutputStream(transfer, 65536));
            output.write(new byte[]{'P', 'G', 'C', 'O', 'P', 'Y', 10, (byte) 255, 13, 10, 0});
            output.writeInt(0);
            output.writeInt(0);
            rows.write(new Fields(output, columns));
            output.writeShort(-1);
            output.flush();
            transfer.copy.endCopy();
            return true;
        } catch (IOException failure) {
            if (failure.getCause() instanceof SQLException sqlFailure) throw sqlFailure;
            throw new SQLException("Snapshot COPY stream failed", failure);
        }
    }

    static final class Fields {
        private final DataOutputStream output;
        private final int columns;
        Fields(DataOutputStream output, int columns) { this.output = output; this.columns = columns; }
        void row() throws IOException {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Snapshot persistence interrupted");
            output.writeShort(columns);
        }
        void value(Object value) throws IOException {
            if (value == null) output.writeInt(-1);
            else if (value instanceof Integer number) { output.writeInt(4); output.writeInt(number); }
            else if (value instanceof Long number) { output.writeInt(8); output.writeLong(number); }
            else if (value instanceof Boolean flag) { output.writeInt(1); output.writeBoolean(flag); }
            else if (value instanceof java.time.LocalDate date) {
                output.writeInt(4);
                output.writeInt(Math.toIntExact(date.toEpochDay() - java.time.LocalDate.of(2000, 1, 1).toEpochDay()));
            } else if (value instanceof String text) {
                byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
                output.writeInt(bytes.length); output.write(bytes);
            } else throw new IllegalArgumentException("Unsupported snapshot COPY type: " + value.getClass().getName());
        }
    }

    private static final class Transfer extends OutputStream {
        private final CopyIn copy;
        Transfer(CopyIn copy) { this.copy = copy; }
        @Override public void write(int value) throws IOException { write(new byte[]{(byte) value}, 0, 1); }
        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            try { copy.writeToCopy(bytes, offset, length); }
            catch (SQLException failure) { throw new IOException(failure); }
        }
        @Override public void close() throws IOException {
            if (copy.isActive()) {
                try { copy.cancelCopy(); }
                catch (SQLException failure) { throw new IOException(failure); }
            }
        }
    }
}
