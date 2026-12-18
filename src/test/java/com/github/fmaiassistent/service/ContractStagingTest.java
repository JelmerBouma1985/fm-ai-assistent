package com.github.fmaiassistent.service;

import com.github.fmaiassistent.config.EmbeddedPostgresTest;
import com.github.fmaiassistent.domain.ContractSnapshot;
import com.github.fmaiassistent.exporter.ContractStream;
import com.github.fmaiassistent.exporter.PlayerExporter;
import com.github.fmaiassistent.exporter.StaffExporter;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@EmbeddedPostgresTest
@DataJpaTest(showSql = false)
@Import(SnapshotDatabaseWriter.class)
class ContractStagingTest {
    @Autowired SnapshotDatabaseWriter writer;
    @Autowired JdbcTemplate jdbc;

    @Test void stagedBatchesRemainPrivateUntilBothOwnerTablesAreReady() {
        writer.stageContracts(List.of(entry(123, false)), 1);
        writer.stageContracts(List.of(entry(456, true)), 2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM player_contracts", Long.class)).isZero();
        writer.savePlayers(new PlayerExporter.ExportResult("", List.of(Map.of("unique_id", 123L, "name", "Player"))),
                Map.of(), true);
        writer.saveStaff(new StaffExporter.ExportResult("", List.of(Map.of("unique_id", 456L, "name", "Staff"))),
                Map.of(), true);
        writer.publishContracts(2);
        assertThat(jdbc.queryForList("""
                SELECT owner_uid FROM player_contracts c JOIN contract_terms t ON t.contract_id=c.id
                WHERE t.value_raw=c.owner_uid AND t.raw_hex='abcd'
                  AND (c.player_id=1 OR c.staff_id=1) ORDER BY c.id
                """, Long.class)).containsExactly(123L, 456L);
    }

    private static ContractStream.Entry entry(long uid, boolean staff) {
        var term = new ContractSnapshot.Term("FULL_68", 0, "abcd", uid, 0, 1);
        var contract = new ContractSnapshot("FULL", -1, uid, null, 3, null, null, null,
                null, null, null, null, null, null, null, null, null, null, "00".repeat(200), null, List.of(term));
        return new ContractStream.Entry(1, staff, NativeModuleProfile.FM27_SHA256, contract, null);
    }
}
