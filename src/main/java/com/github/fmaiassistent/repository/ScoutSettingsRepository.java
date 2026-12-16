package com.github.fmaiassistent.repository;

import com.github.fmaiassistent.domain.entity.ScoutSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScoutSettingsRepository extends JpaRepository<ScoutSettingsEntity, Integer> {
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO scout_settings (id, scouting_mode) VALUES (1, :mode)
            ON CONFLICT (id) DO UPDATE SET scouting_mode = EXCLUDED.scouting_mode
            """, nativeQuery = true)
    void saveMode(@Param("mode") String mode);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO scout_settings (id, warn_for_large_batch) VALUES (1, :warning)
            ON CONFLICT (id) DO UPDATE SET warn_for_large_batch = EXCLUDED.warn_for_large_batch
            """, nativeQuery = true)
    void saveWarning(@Param("warning") boolean warning);
}
