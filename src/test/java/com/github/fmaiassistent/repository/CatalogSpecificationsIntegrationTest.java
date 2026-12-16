package com.github.fmaiassistent.repository;

import com.github.fmaiassistent.domain.entity.ClubEntity;
import com.github.fmaiassistent.domain.entity.CompetitionEntity;
import com.github.fmaiassistent.domain.entity.PlayerEntity;
import com.github.fmaiassistent.exporter.PlayerExporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@com.github.fmaiassistent.config.EmbeddedPostgresTest
@DataJpaTest(properties = {
        "spring.jpa.show-sql=false",
        "logging.level.liquibase=warn"
})
class CatalogSpecificationsIntegrationTest {
    @Autowired private PlayerRepository players;
    @Autowired private ClubRepository clubs;
    @Autowired private CompetitionRepository competitions;

    @Test
    void shortlistRestrictsPagesAndCountsAndAnEmptyShortlistNeverShowsTheWholeCatalog() {
        var club = clubs.save(club("Test club", "League", "Nation", "Male", 1L));
        players.saveAll(List.of(
                player("Target", 101L, 23, 151, 160, 18, 20_000, club),
                player("Other", 102L, 31, 145, 145, 12, 60_000, club)));
        var shortlist = CatalogSpecifications.players(PlayerFilterCriteria.empty(), List.of(101L, 999L));
        assertThat(players.count(shortlist)).isEqualTo(1);
        assertThat(players.findAll(shortlist, org.springframework.data.domain.PageRequest.of(0, 1)).getContent())
                .extracting(PlayerEntity::getUniqueId).containsExactly(101L);
        var otherFilter = new PlayerFilterCriteria("Other", null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, false, false, false, Map.of(), Map.of());
        assertThat(players.count(CatalogSpecifications.players(otherFilter, List.of(101L)))).isZero();
        assertThat(players.count(CatalogSpecifications.players(PlayerFilterCriteria.empty(), List.of()))).isZero();
        assertThat(players.count(CatalogSpecifications.players(PlayerFilterCriteria.empty(), null))).isEqualTo(2);
    }

    @Test
    void filtersPlayersInTheDatabaseAcrossCatalogRelationshipsAndNumericFields() {
        CompetitionEntity eredivisie = competition("Eredivisie", "Netherlands", "Male", 1L);
        competitions.save(eredivisie);
        ClubEntity heerenveen = club("sc Heerenveen", "Eredivisie", "Netherlands", "Male", 2L);
        heerenveen.setCompetitionEntity(eredivisie);
        clubs.save(heerenveen);
        players.saveAll(List.of(
                player("100% Talent", 101L, 23, 151, 160, 18, 20_000, heerenveen),
                player("Older Player", 102L, 31, 145, 145, 12, 60_000, heerenveen)));

        assertThat(players.findAll()).extracting(PlayerEntity::getUniqueId)
                .containsExactlyInAnyOrder(101L, 102L);
        PlayerEntity persistedTalent = players.findFirstByUniqueId(101L).orElseThrow();
        assertThat(List.of(
                persistedTalent.getAge(), persistedTalent.getCa(), persistedTalent.getPa(),
                persistedTalent.getDefenderCentral(), persistedTalent.getSalaryWeeklyRaw()))
                .containsExactly(23, 151, 160, 18, 20_000);
        assertThat(players.findAll(CatalogSpecifications.players(new PlayerFilterCriteria(
                "%", null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, false, false, false, Map.of(), Map.of()))))
                .extracting(PlayerEntity::getUniqueId).containsExactly(101L);
        assertThat(players.findAll(CatalogSpecifications.players(new PlayerFilterCriteria(
                null, "Male", "Netherlands", "Eredivisie", "sc Heerenveen",
                null, null, null, null, "Dutch",
                null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, false, false, false, Map.of(), Map.of()))))
                .extracting(PlayerEntity::getUniqueId).containsExactlyInAnyOrder(101L, 102L);
        assertThat(players.findAll(CatalogSpecifications.players(new PlayerFilterCriteria(
                null, null, null, null, null,
                18, 24, null, null, null,
                null, null, null, null, null, null,
                150, null, 155, null, null, null,
                null, null, 30_000L, false, false, false, Map.of("DEFENDER_CENTRAL", 15), Map.of()))))
                .extracting(PlayerEntity::getUniqueId).containsExactly(101L);

        PlayerFilterCriteria filter = new PlayerFilterCriteria(
                "%", "Male", "Netherlands", "Eredivisie", "sc Heerenveen",
                18, 24, null, null, "Dutch",
                null, null, null, null, null, null,
                150, null, 155, null, null, null,
                null, null, 30_000L,
                false, false, false,
                Map.of("DEFENDER_CENTRAL", 15), Map.of());

        assertThat(players.findAll(CatalogSpecifications.players(filter)))
                .extracting(PlayerEntity::getUniqueId)
                .containsExactly(101L);
    }

    @Test
    void filtersPlayersByEachListingStatusAndByBothTogether() {
        players.saveAll(List.of(
                PlayerEntity.fromExportRow(Map.of("unique_id", 201L, "name", "Transfer only",
                        "transfer_listed", true, "listed_for_loan", false)),
                PlayerEntity.fromExportRow(Map.of("unique_id", 202L, "name", "Loan only",
                        "transfer_listed", false, "listed_for_loan", true)),
                PlayerEntity.fromExportRow(Map.of("unique_id", 203L, "name", "Both listings",
                        "transfer_listed", true, "listed_for_loan", true)),
                PlayerEntity.fromExportRow(Map.of("unique_id", 204L, "name", "Unknown listings"))));

        assertThat(players.findAll(CatalogSpecifications.players(listingFilter(true, false))))
                .extracting(PlayerEntity::getUniqueId).containsExactlyInAnyOrder(201L, 203L);
        assertThat(players.findAll(CatalogSpecifications.players(listingFilter(false, true))))
                .extracting(PlayerEntity::getUniqueId).containsExactlyInAnyOrder(202L, 203L);
        assertThat(players.findAll(CatalogSpecifications.players(listingFilter(true, true))))
                .extracting(PlayerEntity::getUniqueId).containsExactly(203L);
        var listedShortlist = CatalogSpecifications.players(listingFilter(true, false), List.of(202L, 203L));
        assertThat(players.findAll(listedShortlist)).extracting(PlayerEntity::getUniqueId).containsExactly(203L);
        assertThat(players.count(listedShortlist)).isEqualTo(1);
        assertThat(players.findAll(CatalogSpecifications.players(PlayerFilterCriteria.empty())))
                .extracting(PlayerEntity::getUniqueId).containsExactlyInAnyOrder(201L, 202L, 203L, 204L);
    }

    @Test
    void withoutClubFilterHandlesEmptyNamesAndRelationshipsAndCombinesWithOtherFilters() {
        var club = clubs.save(club("Test club", "League", "Nation", "Male", 1L));
        var registered = PlayerEntity.fromExportRow(Map.of("unique_id", 305L, "name", "Registered"));
        registered.setClubEntity(club);
        var playing = PlayerEntity.fromExportRow(Map.of("unique_id", 306L, "name", "Playing"));
        playing.setPlayingClubEntity(club);
        players.saveAll(List.of(
                PlayerEntity.fromExportRow(Map.of("unique_id", 301L, "name", "Free null")),
                PlayerEntity.fromExportRow(Map.of("unique_id", 302L, "name", "Free blank",
                        "club", "", "playing_club", "  ")),
                PlayerEntity.fromExportRow(Map.of("unique_id", 303L, "name", "Contracted",
                        "club", "Unlinked club")),
                PlayerEntity.fromExportRow(Map.of("unique_id", 304L, "name", "On loan",
                        "playing_club", "Unlinked club")),
                registered, playing));
        var filter = new PlayerFilterCriteria(
                null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                false, false, true, Map.of(), Map.of());
        assertThat(filter.isEmpty()).isFalse();
        assertThat(PlayerFilterCriteria.empty().isEmpty()).isTrue();
        var specification = CatalogSpecifications.players(filter);
        assertThat(players.findAll(specification)).extracting(PlayerEntity::getUniqueId)
                .containsExactlyInAnyOrder(301L, 302L);
        assertThat(players.count(specification)).isEqualTo(2);
        assertThat(players.findAll(specification, org.springframework.data.domain.PageRequest.of(0, 1))
                .getTotalElements()).isEqualTo(2);
        assertThat(players.findAll(CatalogSpecifications.players(filter, List.of(302L, 303L))))
                .extracting(PlayerEntity::getUniqueId).containsExactly(302L);
        var namedFilter = new PlayerFilterCriteria(
                "blank", null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                false, false, true, Map.of(), Map.of());
        assertThat(players.findAll(CatalogSpecifications.players(namedFilter)))
                .extracting(PlayerEntity::getUniqueId).containsExactly(302L);
        assertThat(players.count(CatalogSpecifications.players(PlayerFilterCriteria.empty()))).isEqualTo(6);
    }

    private static PlayerFilterCriteria listingFilter(boolean transferListedOnly, boolean loanListedOnly) {
        PlayerFilterCriteria filter = new PlayerFilterCriteria(
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, transferListedOnly, loanListedOnly, false, Map.of(), Map.of());
        assertThat(filter.isEmpty()).isFalse();
        return filter;
    }

    private static CompetitionEntity competition(
            String name, String nation, String gender, long address) {
        return CompetitionEntity.fromExportRow(Map.of(
                "sourceAddress", address,
                "name", name,
                "nation", nation,
                "reputation", 160,
                "gender", gender));
    }

    private static ClubEntity club(
            String name, String competition, String nation, String gender, long address) {
        return ClubEntity.fromExportRow(Map.of(
                "sourceAddress", address,
                "name", name,
                "competition", competition,
                "nation", nation,
                "gender", gender,
                "reputation", 7_000));
    }

    private static PlayerEntity player(
            String name,
            long uniqueId,
            int age,
            int ca,
            int pa,
            int defenderCentral,
            int salary,
            ClubEntity club) {
        Map<String, Object> row = new HashMap<>();
        PlayerExporter.FIELD_NAMES.forEach(field -> row.put(field, null));
        row.put("name", name);
        row.put("unique_id", uniqueId);
        row.put("age", age);
        row.put("ca", ca);
        row.put("pa", pa);
        row.put("DefenderCentral", defenderCentral);
        row.put("salary_weekly_raw", salary);
        row.put("nationality", "Dutch");
        row.put("gender", "Male");
        row.put("club", club.getName());
        row.put("playing_club", club.getName());
        PlayerEntity player = PlayerEntity.fromExportRow(row);
        player.setClubEntity(club);
        player.setPlayingClubEntity(club);
        return player;
    }
}
