package com.github.fmaiassistent.repository;

import com.github.fmaiassistent.config.JCacheConfiguration;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class DatabaseService {

    private static final List<String> SNAPSHOT_TABLES = List.of(
            "CONTRACT_TERMS",
            "PLAYER_CONTRACTS",
            "FIXTURES",
            "PLAYERS",
            "STAFF",
            "CLUBS",
            "CLUB_RECORDS",
            "COMPETITION_NAME_RECORDS",
            "AWARD_NAME_RECORDS",
            "COMPETITIONS",
            "LOAD_METADATA"
    );
    private final JdbcTemplate jdbcTemplate;

    public DatabaseService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = JCacheConfiguration.NATIONS_CACHE, allEntries = true),
            @CacheEvict(cacheNames = JCacheConfiguration.COMPETITIONS_CACHE, allEntries = true),
            @CacheEvict(cacheNames = JCacheConfiguration.COMPETITION_GENDERS_CACHE, allEntries = true),
            @CacheEvict(cacheNames = JCacheConfiguration.CLUB_NAMES_CACHE, allEntries = true)
    })
    @Transactional
    public void clearAllTables() {
        // PostgreSQL rolls TRUNCATE back with the replacement transaction. List every FK
        // dependent explicitly: CASCADE must never reach tactics, recruitment or the catalogue.
        jdbcTemplate.execute("TRUNCATE TABLE " + snapshotTables() + " RESTART IDENTITY RESTRICT");
    }

    @Transactional
    public void analyzeSnapshot() {
        jdbcTemplate.execute("ANALYZE " + snapshotTables());
    }

    private String snapshotTables() {
        return SNAPSHOT_TABLES.stream().map(this::quote).collect(java.util.stream.Collectors.joining(","));
    }

    private String quote(String identifier) {
        return "\"" + identifier.toLowerCase(java.util.Locale.ROOT).replace("\"", "\"\"") + "\"";
    }
}
