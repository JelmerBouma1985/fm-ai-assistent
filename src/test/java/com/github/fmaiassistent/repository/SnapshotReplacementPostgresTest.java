package com.github.fmaiassistent.repository;

import com.github.fmaiassistent.config.EmbeddedPostgresTest;
import com.github.fmaiassistent.domain.entity.LoadMetadataEntity;
import com.github.fmaiassistent.exporter.Fm27CapturedContractsTest;
import com.github.fmaiassistent.exporter.PlayerExporter;
import com.github.fmaiassistent.memory.ContractRecordLayout;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import com.github.fmaiassistent.service.SnapshotDatabaseWriter;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

@EmbeddedPostgresTest
@DataJpaTest(showSql = false, properties = {"spring.jpa.show-sql=false", "logging.level.liquibase=warn"})
@Import({DatabaseService.class, SnapshotDatabaseWriter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SnapshotReplacementPostgresTest {
    @Autowired DatabaseService database;
    @Autowired SnapshotDatabaseWriter writer;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;

    @Test void copyPreservesUtf8ControlCharactersNullsAndNumericWidths() {
        String name = "Quoted \"name\" \\N\t\n\r caf\u00e9 \u6f22\u5b57";
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of(
                    "unique_id", 0xffffffffL, "name", name, "salary_weekly_raw", Integer.MAX_VALUE,
                    "fatigue", -1000, "on_duty", true, "player_traits", ""),
                    Map.of("unique_id", 1L, "name", "\\N"))), Map.of());
        });
        assertThat(jdbc.queryForMap("SELECT name,salary_weekly_raw,fatigue,on_duty,player_traits,condition FROM players WHERE unique_id=4294967295"))
                .containsEntry("name", name).containsEntry("salary_weekly_raw", Integer.MAX_VALUE)
                .containsEntry("fatigue", -1000).containsEntry("on_duty", true)
                .containsEntry("player_traits", "").containsEntry("condition", null);
        assertThat(jdbc.queryForObject("SELECT name FROM players WHERE unique_id=1", String.class)).isEqualTo("\\N");
    }

    @Test void aCopyFailureRestoresTheOldSnapshotAndReleasesTheCopyProtocol() {
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(
                    Map.of("unique_id", 1L, "name", "Valid"),
                    Map.of("unique_id", 2L, "name", "x".repeat(1025)))), Map.of());
        })).isInstanceOf(DataAccessException.class);
        assertThat(jdbc.queryForObject("SELECT name FROM players", String.class)).isEqualTo("Old player");
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of("unique_id", 3L, "name", "Recovered"))), Map.of());
        });
        assertThat(jdbc.queryForObject("SELECT name FROM players", String.class)).isEqualTo("Recovered");
    }

    @Test void aClientSideEncodingFailureCancelsCopyAndRollsBackTheReplacement() {
        Object invalidName = new Object() {
            @Override public String toString() { throw new IllegalStateException("Encoding interrupted"); }
        };
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of("unique_id", 1L, "name", invalidName))), Map.of());
        })).isInstanceOf(IllegalStateException.class).hasMessage("Encoding interrupted");
        assertThat(jdbc.queryForObject("SELECT name FROM players", String.class)).isEqualTo("Old player");
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of("unique_id", 2L, "name", "Recovered"))), Map.of());
        });
        assertThat(jdbc.queryForObject("SELECT name FROM players", String.class)).isEqualTo("Recovered");
    }

    @Test void contractAndTermBatchesKeepTheirOwnersAcrossMultipleBatchBoundaries() throws Exception {
        var fixture = Fm27CapturedContractsTest.fixtures().get(0);
        var capture = Fm27CapturedContractsTest.exporter(fixture, ContractRecordLayout.current())
                .read(fixture.path("person").asLong(), fixture.path("uid").asLong());
        var rows = IntStream.range(0, 1050).mapToObj(index -> Map.<String, Object>of(
                "unique_id", fixture.path("uid").asLong(), "name", "Player " + index,
                "_contract_profile", NativeModuleProfile.FM27_SHA256, "_contracts", capture)).toList();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", rows), Map.of());
        });
        assertThat(count("player_contracts")).isEqualTo(1050L * capture.size());
        assertThat(count("contract_terms")).isEqualTo(1050L * capture.stream().mapToLong(c -> c.terms().size()).sum());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM player_contracts c JOIN players p ON p.id=c.player_id WHERE c.owner_uid=p.unique_id", Long.class))
                .isEqualTo(count("player_contracts"));
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT c.player_id) FROM contract_terms t JOIN player_contracts c ON c.id=t.contract_id", Long.class))
                .isEqualTo(1050);
    }

    @BeforeEach void oldSnapshotAndUserData() throws Exception {
        database.clearAllTables();
        var fixture = Fm27CapturedContractsTest.fixtures().get(0);
        long uid = fixture.path("uid").asLong();
        var contracts = Fm27CapturedContractsTest.exporter(fixture, ContractRecordLayout.current())
                .read(fixture.path("person").asLong(), uid);
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            jdbc.update("INSERT INTO competitions (id,name) VALUES (11,'Old competition')");
            jdbc.update("INSERT INTO clubs (id,name,competition_id) VALUES (11,'Old club',11)");
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of(
                    "unique_id", uid, "name", "Old player", "_club_address", 123L,
                    "_contract_profile", NativeModuleProfile.FM27_SHA256, "_contracts", contracts))), Map.of(123L, 11L));
            writer.saveMetadata(List.of(new LoadMetadataEntity("snapshot_id", "old")));
            jdbc.update("INSERT INTO tactic_context (id,file_name,fmf_data,fingerprint,uploaded_at,enabled) "
                    + "VALUES (1,'keep.fmf',?,'keep','2026-01-01',true) ON CONFLICT (id) DO NOTHING", new byte[]{1, 2, -1});
            jdbc.update("INSERT INTO recruitment_case (career_key,player_unique_id,note) VALUES ('career',1234,'keep') "
                    + "ON CONFLICT (career_key,player_unique_id) DO NOTHING");
        });
    }

    @Test void successfulReplacementBatchesWideRowsAndKeepsUserDataAndCatalogue() {
        long roles = count("fm_role");
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            var rows = IntStream.range(0, 1050).mapToObj(index -> Map.<String, Object>of(
                    "unique_id", 10000L + index, "name", "Player " + index, "ca", 150, "condition", 9500,
                    "sharpness", 10000, "fatigue", -250, "on_duty", true, "player_traits", "")).toList();
            writer.savePlayers(new PlayerExporter.ExportResult("", rows), Map.of());
            writer.saveMetadata(List.of(new LoadMetadataEntity("snapshot_id", "new"),
                    new LoadMetadataEntity("empty", ""), new LoadMetadataEntity("unknown", null)));
            database.analyzeSnapshot();
        });
        assertThat(count("players")).isEqualTo(1050);
        assertThat(count("player_contracts")).isZero();
        assertThat(count("contract_terms")).isZero();
        assertThat(jdbc.queryForObject("SELECT name FROM players WHERE unique_id=11049", String.class)).isEqualTo("Player 1049");
        assertThat(jdbc.queryForMap("SELECT ca,condition,sharpness,fatigue,on_duty,player_traits FROM players WHERE unique_id=10000"))
                .containsEntry("ca", 150).containsEntry("condition", 9500).containsEntry("sharpness", 10000)
                .containsEntry("fatigue", -250).containsEntry("on_duty", true).containsEntry("player_traits", "");
        assertThat(jdbc.queryForObject("SELECT meta_value FROM load_metadata WHERE meta_key='snapshot_id'", String.class)).isEqualTo("new");
        assertThat(jdbc.queryForObject("SELECT meta_value FROM load_metadata WHERE meta_key='empty'", String.class)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT meta_value FROM load_metadata WHERE meta_key='unknown'", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT reltuples::bigint FROM pg_class WHERE oid='players'::regclass", Long.class)).isEqualTo(1050);
        assertUserData(roles);
    }

    @Test void aLateBatchFailureRollsBackTruncateAndEveryReplacementInsert() {
        long contracts = count("player_contracts"), terms = count("contract_terms"), roles = count("fm_role");
        assertThat(contracts).isPositive();
        assertThat(terms).isPositive();
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            database.clearAllTables();
            writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of("unique_id", 999L, "name", "New player"))), Map.of());
            writer.saveMetadata(List.of(new LoadMetadataEntity("snapshot_id", "new"),
                    new LoadMetadataEntity("snapshot_id", "duplicate key fails after inserts")));
        })).isInstanceOf(DataAccessException.class);
        assertThat(count("players")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT name FROM players", String.class)).isEqualTo("Old player");
        assertThat(count("player_contracts")).isEqualTo(contracts);
        assertThat(count("contract_terms")).isEqualTo(terms);
        assertThat(count("clubs")).isEqualTo(1);
        assertThat(count("competitions")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT meta_value FROM load_metadata WHERE meta_key='snapshot_id'", String.class)).isEqualTo("old");
        assertUserData(roles);
    }

    private long count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class); }
    private void assertUserData(long roles) {
        assertThat(jdbc.queryForObject("SELECT fmf_data FROM tactic_context WHERE id=1", byte[].class)).isEqualTo(new byte[]{1, 2, -1});
        assertThat(jdbc.queryForObject("SELECT note FROM recruitment_case WHERE career_key='career' AND player_unique_id=1234", String.class)).isEqualTo("keep");
        assertThat(count("fm_role")).isEqualTo(roles).isPositive();
    }
}
