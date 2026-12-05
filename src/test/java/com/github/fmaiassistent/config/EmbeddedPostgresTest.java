package com.github.fmaiassistent.config;

import com.zaxxer.hikari.HikariDataSource;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.lang.annotation.*;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/** Real PostgreSQL with a separate database for each Spring test context; never opens user data. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(EmbeddedPostgresTest.Configuration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "app.database.embedded=false")
public @interface EmbeddedPostgresTest {
    @TestConfiguration(proxyBeanMethods = false)
    class Configuration {
        private static EmbeddedPostgres server;
        private static final AtomicInteger databases = new AtomicInteger();

        @Bean(destroyMethod = "close")
        synchronized HikariDataSource dataSource() throws IOException, SQLException {
            if (server == null) server = EmbeddedPostgres.builder()
                    .setLocaleConfig("locale", "C")
                    .setLocaleConfig("locale-provider", "builtin")
                    .setLocaleConfig("builtin-locale", "C.UTF-8")
                    .setServerConfig("listen_addresses", "127.0.0.1")
                    .setServerConfig("shared_buffers", "16MB").start();
            String name = "test_" + databases.incrementAndGet();
            try (var connection = server.getPostgresDatabase().getConnection(); var sql = connection.createStatement()) {
                sql.execute("CREATE DATABASE " + name);
            }
            var pool = new HikariDataSource();
            pool.setJdbcUrl(server.getJdbcUrl("postgres", name));
            pool.setUsername("postgres");
            pool.setMaximumPoolSize(3);
            pool.setMinimumIdle(1);
            pool.addDataSourceProperty("reWriteBatchedInserts", "true");
            return pool;
        }
    }
}
