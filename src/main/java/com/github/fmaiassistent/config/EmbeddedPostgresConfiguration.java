package com.github.fmaiassistent.config;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.database.embedded", havingValue = "true", matchIfMissing = true)
public class EmbeddedPostgresConfiguration {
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
