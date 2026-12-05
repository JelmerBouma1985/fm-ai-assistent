package com.github.fmaiassistent.config;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;

/** Owns a persistent PostgreSQL cluster and excludes a second application before initdb can run. */
public final class EmbeddedPostgresDatabase implements AutoCloseable {
    private final FileChannel channel;
    private final FileLock lock;
    private final EmbeddedPostgres postgres;

    public EmbeddedPostgresDatabase(Path directory) throws IOException {
        Path data = directory.toAbsolutePath().normalize();
        Files.createDirectories(data.getParent());
        channel = FileChannel.open(data.resolveSibling(data.getFileName() + ".lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock acquired;
        try {
            acquired = channel.tryLock();
            if (acquired == null) throw new IOException("The application database is already in use");
        } catch (IOException | OverlappingFileLockException failure) {
            channel.close();
            throw new IOException("The application database is already in use", failure);
        }
        lock = acquired;
        try {
            if (Files.exists(data)) {
                try (var entries = Files.list(data)) {
                    if (entries.findAny().isPresent() && (!Files.isRegularFile(data.resolve("PG_VERSION"))
                            || !Files.isRegularFile(data.resolve("postgresql.conf"))))
                        throw new IOException("Incomplete PostgreSQL data directory; preserve it and choose a new database directory");
                }
                if (Files.isRegularFile(data.resolve("PG_VERSION"))) {
                    try (var input = Files.newInputStream(data.resolve("PG_VERSION"))) {
                        if (!new String(input.readNBytes(17), java.nio.charset.StandardCharsets.US_ASCII).trim().equals("19"))
                            throw new IOException("The embedded database requires a PostgreSQL 19 data directory");
                    }
                }
            }
            postgres = EmbeddedPostgres.builder().setDataDirectory(data).setCleanDataDirectory(false)
                    .setRegisterShutdownHook(false).setPort(0).setPGStartupWait(Duration.ofSeconds(60))
                    // Avoid inheriting OS locale names that initdb cannot accept (e.g. Turkish on Windows).
                    .setLocaleConfig("locale", "C")
                    .setLocaleConfig("locale-provider", "builtin")
                    .setLocaleConfig("builtin-locale", "C.UTF-8")
                    .setServerConfig("listen_addresses", "127.0.0.1")
                    .setServerConfig("unix_socket_directories", "")
                    .setServerConfig("fsync", "on").setServerConfig("full_page_writes", "on")
                    .setServerConfig("synchronous_commit", "on").start();
        } catch (IOException | RuntimeException failure) {
            lock.release();
            channel.close();
            throw failure;
        }
    }

    public String jdbcUrl() { return postgres.getJdbcUrl("postgres", "postgres"); }

    @Override public void close() throws IOException {
        try { postgres.close(); }
        finally {
            try { lock.release(); }
            finally { channel.close(); }
        }
    }
}
