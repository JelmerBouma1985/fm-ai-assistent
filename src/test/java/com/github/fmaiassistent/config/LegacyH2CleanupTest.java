package com.github.fmaiassistent.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import static org.assertj.core.api.Assertions.*;

class LegacyH2CleanupTest {
    @TempDir Path home;

    @Test void deletesOnlyLegacyH2FilesAfterSuccessfulStartupAndAllowsRestarts() throws Exception {
        Path directory = Files.createDirectory(home.resolve(".fm-ai-assistent"));
        var oldFiles = new ArrayList<Path>();
        for (String suffix : new String[]{".mv.db", ".trace.db", ".lock.db", ".temp.db"})
            oldFiles.add(Files.writeString(directory.resolve("fm-ai-assistent" + suffix), "old H2"));
        Path postgres = Files.createDirectory(directory.resolve("postgresql-19"));
        Path postgresVersion = Files.writeString(postgres.resolve("PG_VERSION"), "19");
        Path unrelated = Files.writeString(directory.resolve("other.mv.db"), "keep");
        Path backup = Files.writeString(directory.resolve("fm-ai-assistent.mv.db.bak"), "keep");
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean("legacyH2Cleanup", org.springframework.context.ApplicationListener.class,
                    () -> new EmbeddedPostgresConfiguration().legacyH2Cleanup(home));
            context.refresh();
            oldFiles.forEach(file -> assertThat(file).exists());

            var ready = new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO);
            context.publishEvent(ready);
            oldFiles.forEach(file -> assertThat(file).doesNotExist());
            assertThat(Files.readString(postgresVersion)).isEqualTo("19");
            assertThat(Files.readString(unrelated)).isEqualTo("keep");
            assertThat(Files.readString(backup)).isEqualTo("keep");
            assertThatCode(() -> context.publishEvent(ready)).doesNotThrowAnyException();
        }
    }

    @Test void doesNotDeleteDirectoriesOrTheirContents() throws Exception {
        Path legacy = Files.createDirectories(home.resolve(".fm-ai-assistent/fm-ai-assistent.mv.db"));
        Path contents = Files.writeString(legacy.resolve("keep"), "keep");
        new EmbeddedPostgresConfiguration().legacyH2Cleanup(home).onApplicationEvent(null);
        assertThat(Files.readString(contents)).isEqualTo("keep");
    }

    @Test void missingLegacyDirectoryNeedsNoSetup() {
        assertThatCode(() -> new EmbeddedPostgresConfiguration().legacyH2Cleanup(home).onApplicationEvent(null))
                .doesNotThrowAnyException();
        assertThat(home.resolve(".fm-ai-assistent")).doesNotExist();
    }

    @Test void externalDatabaseDoesNotRegisterCleanup() {
        new ApplicationContextRunner().withUserConfiguration(EmbeddedPostgresConfiguration.class)
                .withPropertyValues("app.database.embedded=false")
                .run(context -> assertThat(context).doesNotHaveBean("legacyH2Cleanup"));
    }
}
