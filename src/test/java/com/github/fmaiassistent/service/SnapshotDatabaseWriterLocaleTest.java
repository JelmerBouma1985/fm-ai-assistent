package com.github.fmaiassistent.service;

import com.github.fmaiassistent.config.EmbeddedPostgresTest;
import com.github.fmaiassistent.domain.entity.ClubEntity;
import com.github.fmaiassistent.domain.entity.CompetitionEntity;
import com.github.fmaiassistent.exporter.CompetitionExporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import javax.sql.DataSource;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ResourceLock("java.util.Locale.default")
@SpringJUnitConfig(EmbeddedPostgresTest.Configuration.class)
class SnapshotDatabaseWriterLocaleTest {
    private final JdbcTemplate jdbc;

    @Autowired
    SnapshotDatabaseWriterLocaleTest(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void insertsAndMapsCompetitionColumnsUnderTurkishLocale() {
        Locale previous = Locale.getDefault();
        Locale previousDisplay = Locale.getDefault(Locale.Category.DISPLAY);
        Locale previousFormat = Locale.getDefault(Locale.Category.FORMAT);
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            jdbc.execute("CREATE TABLE competitions (id BIGINT PRIMARY KEY, source_address BIGINT, "
                    + "name VARCHAR(1024), nation VARCHAR(1024), reputation INT, gender VARCHAR(1024))");
            Map<String, Object> row = Map.of("sourceAddress", 65536L, "name", "Test League",
                    "nation", "Türkiye", "reputation", 150, "gender", "Male");

            var ids = new SnapshotDatabaseWriter(jdbc)
                    .saveCompetitions(new CompetitionExporter.ExportResult(List.of(row)));

            assertThat(ids).containsEntry(65536L, 1L);
            assertThat(jdbc.queryForMap("SELECT nation, reputation FROM competitions WHERE id = 1"))
                    .containsEntry("nation", "Türkiye").containsEntry("reputation", 150);
            assertThat(CompetitionEntity.fromExportRow(row).toApiMap())
                    .containsEntry("NATION", "Türkiye").containsEntry("REPUTATION", 150);
            assertThat(ClubEntity.fromExportRow(row).toApiMap())
                    .containsEntry("NATION", "Türkiye").containsEntry("REPUTATION", 150);
        } finally {
            Locale.setDefault(previous);
            Locale.setDefault(Locale.Category.DISPLAY, previousDisplay);
            Locale.setDefault(Locale.Category.FORMAT, previousFormat);
        }
    }
}
