package com.github.fmaiassistent.repository;

import com.github.fmaiassistent.config.EmbeddedPostgresTest;
import com.github.fmaiassistent.domain.entity.TacticContextEntity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import static org.assertj.core.api.Assertions.assertThat;

@EmbeddedPostgresTest
@DataJpaTest(showSql = false, properties = {"spring.jpa.show-sql=false", "logging.level.liquibase=warn"})
class TacticContextPostgresPersistenceTest {
    @Autowired TacticContextRepository tactics;
    @Autowired EntityManager entities;

    @Test void binaryTacticBytesRoundTripThroughPostgresWithoutLargeObjectOids() {
        byte[] bytes = {0, 1, 2, -1, -128, 0, 127};
        tactics.saveAndFlush(new TacticContextEntity("test.fmf", bytes, "test-fingerprint"));
        entities.clear();
        assertThat(tactics.findById(1).orElseThrow().getFmfData()).isEqualTo(bytes);
    }
}
