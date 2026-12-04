package com.github.fmaiassistent.config;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.database.embedded", havingValue = "true", matchIfMissing = true)
public class EmbeddedPostgresConfiguration {
    private static final Logger log = LoggerFactory.getLogger(EmbeddedPostgresConfiguration.class);

    @Bean
    ApplicationListener<ApplicationReadyEvent> legacyH2Cleanup(@Value("${user.home}") Path home) {
        // Wait until Liquibase, JPA and application startup have all succeeded.
        return event -> {
            Path directory = home.resolve(".fm-ai-assistent");
            for (String suffix : new String[]{".mv.db", ".trace.db", ".lock.db", ".temp.db"}) {
                Path file = directory.resolve("fm-ai-assistent" + suffix);
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                try {
                    if (Files.deleteIfExists(file))
                        log.info("Deleted obsolete H2 database file {}", file);
                } catch (IOException failure) {
                    log.warn("Could not delete obsolete H2 database file {}; will retry on next startup", file, failure);
                }
            }
        };
    }

    @Bean(destroyMethod = "close")
    EmbeddedPostgresDatabase embeddedPostgresDatabase(
            @Value("${fmaiassistent.database.directory:${user.home}/.fm-ai-assistent/postgresql-19}") Path directory) throws IOException {
        return new EmbeddedPostgresDatabase(directory);
    }

    // Spring destroys dependent services and this pool before stopping PostgreSQL.
    @Bean(destroyMethod = "close")
    public HikariDataSource dataSource(EmbeddedPostgresDatabase database) {
        var source = new HikariDataSource();
        source.setJdbcUrl(database.jdbcUrl());
        source.setUsername("postgres");
        source.setPoolName("fm-postgresql");
        source.setMaximumPoolSize(10);
        source.addDataSourceProperty("reWriteBatchedInserts", "true");
        return source;
    }
}
