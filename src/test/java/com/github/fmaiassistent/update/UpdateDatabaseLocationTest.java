package com.github.fmaiassistent.update;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class UpdateDatabaseLocationTest {
    @TempDir Path home;
    @Test void standardEmbeddedDatabaseIsCoveredByTheUpdaterBackup() {
        assertThatCode(() -> UpdateCoordinator.requireBackedUpDatabase(new MockEnvironment(), home)).doesNotThrowAnyException();
    }
    @Test void externalOrRelocatedDatabasesNeedManualUpdates() {
        for (var environment : new MockEnvironment[]{
                new MockEnvironment().withProperty("app.database.embedded", "false"),
                new MockEnvironment().withProperty("fmaiassistent.database.directory", home.resolve("elsewhere").toString())})
            assertThatThrownBy(() -> UpdateCoordinator.requireBackedUpDatabase(environment, home))
                    .isInstanceOf(IOException.class).hasMessageContaining("standard home-directory embedded PostgreSQL");
    }
}
