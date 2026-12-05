package com.github.fmaiassistent.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class EmbeddedPostgresDatabaseTest {
    @TempDir Path directory;

    @Test void persistsAcrossRestartsExcludesConcurrentOpenAndStopsAfterThePool() throws Exception {
        Path data = directory.resolve("database with spaces");
        Path oldH2 = directory.resolve("fm-ai-assistent.mv.db");
        Files.writeString(oldH2, "preserve old H2");
        String snapshot = "İstanbul, Iğdır, Şanlıurfa, Çeşme, Ömer, Güneş, ı";
        var configuration = new EmbeddedPostgresConfiguration();
        try (var database = new EmbeddedPostgresDatabase(data); var pool = configuration.dataSource(database)) {
            var jdbc = new JdbcTemplate(pool);
            assertThat(pool.getDataSourceProperties()).containsEntry("reWriteBatchedInserts", "true");
            assertThat(jdbc.queryForObject("SELECT current_setting('server_version_num')::integer", Integer.class))
                    .isBetween(190000, 199999);
            assertThat(jdbc.queryForObject("SHOW fsync", String.class)).isEqualTo("on");
            assertThat(jdbc.queryForObject("SHOW synchronous_commit", String.class)).isEqualTo("on");
            assertThat(jdbc.queryForObject("SHOW full_page_writes", String.class)).isEqualTo("on");
            assertThat(jdbc.queryForObject("SHOW listen_addresses", String.class)).isEqualTo("127.0.0.1");
            assertThat(jdbc.queryForMap("""
                    SELECT datlocprovider::text, datlocale, datcollate, datctype
                    FROM pg_database WHERE datname = current_database()
                    """)).containsEntry("datlocprovider", "b").containsEntry("datlocale", "C.UTF-8")
                    .containsEntry("datcollate", "C").containsEntry("datctype", "C");
            assertThat(jdbc.queryForObject("SHOW server_encoding", String.class)).isEqualTo("UTF8");
            jdbc.execute("CREATE TABLE restart_proof (id INT PRIMARY KEY, value TEXT)");
            jdbc.update("INSERT INTO restart_proof VALUES (1, ?)", snapshot);
            assertThatThrownBy(() -> new EmbeddedPostgresDatabase(data)).isInstanceOf(IOException.class)
                    .hasMessageContaining("already in use");
        }
        assertThat(data.resolve("postmaster.pid")).doesNotExist();
        assertThat(data.resolve("PG_VERSION")).exists();
        try (var database = new EmbeddedPostgresDatabase(data); var pool = configuration.dataSource(database)) {
            assertThat(new JdbcTemplate(pool).queryForObject("SELECT value FROM restart_proof WHERE id=1", String.class))
                    .isEqualTo(snapshot);
        }
        assertThat(Files.readString(oldH2)).isEqualTo("preserve old H2");
    }

    @Test void neverInitializesOverUnrecognizedFilesAndReleasesFailedStartupLock() throws Exception {
        Path data = Files.createDirectory(directory.resolve("existing"));
        Files.writeString(data.resolve("precious-data"), "keep");
        for (int attempt = 0; attempt < 2; attempt++)
            assertThatThrownBy(() -> new EmbeddedPostgresDatabase(data)).isInstanceOf(IOException.class)
                    .hasMessageContaining("Incomplete PostgreSQL data directory");
        assertThat(Files.readString(data.resolve("precious-data"))).isEqualTo("keep");
    }

    @Test void refusesAnIncompatibleMajorVersionWithoutChangingIt() throws Exception {
        Path data = Files.createDirectory(directory.resolve("different-major"));
        Files.writeString(data.resolve("PG_VERSION"), "14\n");
        Files.writeString(data.resolve("postgresql.conf"), "keep");
        assertThatThrownBy(() -> new EmbeddedPostgresDatabase(data)).isInstanceOf(IOException.class)
                .hasMessageContaining("PostgreSQL 19");
        assertThat(Files.readString(data.resolve("PG_VERSION"))).isEqualTo("14\n");
    }
}
