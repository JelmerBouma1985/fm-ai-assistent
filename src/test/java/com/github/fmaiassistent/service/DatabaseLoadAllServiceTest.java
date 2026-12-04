package com.github.fmaiassistent.service;

import com.github.fmaiassistent.domain.entity.LoadMetadataEntity;
import com.github.fmaiassistent.exporter.ClubExporter;
import com.github.fmaiassistent.exporter.CompetitionExporter;
import com.github.fmaiassistent.exporter.PeopleExporter;
import com.github.fmaiassistent.exporter.PlayerExporter;
import com.github.fmaiassistent.exporter.StaffExporter;
import com.github.fmaiassistent.managedclub.ManagedClubContext;
import com.github.fmaiassistent.managedclub.ManagedClubContextService;
import com.github.fmaiassistent.repository.DatabaseService;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseLoadAllServiceTest {
    @Test
    void optionalWarningsPreserveOtherProgressWarningsPersistCoreDataAndClearOnTheNextSuccessfulLoad() throws Exception {
        var fixture = new Fixture();
        var normalPeople = peopleResult(2, 1);
        String contracts = "Detailed contracts and future transfers unavailable";
        String awards = "Award names unavailable";
        String finances = "Detailed club finances unavailable";
        var warnedPeople = new PeopleExporter.ExportResult(normalPeople.players(), normalPeople.staff(), normalPeople.diagnostics(),
                normalPeople.detectedProcessors(), normalPeople.selectedWorkers(), normalPeople.slotCount(), normalPeople.elapsedMillis(),
                normalPeople.slowestWorkerMillis(), List.of(contracts, awards));
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(warnedPeople);
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenReturn(new ClubExporter.ExportResult(
                Collections.nCopies(3, Map.of()), List.of(), null, null, "UEFA unavailable", List.of(finances, awards)));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(Collections.nCopies(4, Map.of())));
        var phases = new ArrayList<String>();
        fixture.service.setPhaseListener(phases::add);
        var reader = mock(com.github.fmaiassistent.memory.ProcessMemoryReader.class);
        long base = 0x10000000L;
        String image = com.github.fmaiassistent.memory.NativeModuleProfile.GAME_PASS_SHA256;
        try (var processes = org.mockito.Mockito.mockStatic(com.github.fmaiassistent.memory.ProcessReaders.class);
             var offsets = org.mockito.Mockito.mockStatic(com.github.fmaiassistent.linux.FmOffsets.class);
             var layouts = org.mockito.Mockito.mockStatic(PlayerRecordLayouts.class)) {
            processes.when(() -> com.github.fmaiassistent.memory.ProcessReaders.open(123)).thenReturn(reader);
            offsets.when(() -> com.github.fmaiassistent.linux.FmOffsets.findGamePluginBase(reader)).thenReturn(base);
            offsets.when(() -> com.github.fmaiassistent.linux.FmOffsets.moduleProfile(reader, base)).thenReturn(image);
            offsets.when(() -> com.github.fmaiassistent.linux.FmOffsets.peopleBounds(reader, 1530, base))
                    .thenReturn(new com.github.fmaiassistent.linux.FmOffsets.Bounds(0x10000L, 0x10018L));
            layouts.when(() -> PlayerRecordLayouts.resolve(java.nio.file.Path.of(System.getProperty("user.home")), image))
                    .thenReturn(new PlayerRecordLayouts.LayoutMatch(PlayerRecordLayouts.LayoutSet.current(), false, 99999999));

            var result = fixture.service.loadAll(123, 1530, null);
            assertThat(result.players()).isEqualTo(2);
            assertThat(result.staff()).isEqualTo(1);
            assertThat(result.clubs()).isEqualTo(3);
            assertThat(result.competitions()).isEqualTo(4);
            verify(fixture.writer).savePlayers(normalPeople.players(), Map.of());
            verify(fixture.writer).saveStaff(normalPeople.staff(), Map.of());
            verify(fixture.writer).saveClubs(any(), any());
            verify(fixture.writer).saveCompetitions(any());
            verify(fixture.writer).saveFixtures(any(), any());
            assertThat(phases).anySatisfy(phase -> assertThat(phase).contains("Unknown FM27 build 99999999", "UEFA", contracts, awards, finances));

            when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(normalPeople);
            when(fixture.clubs.exportAllClubs(123, 1530, null)).thenReturn(new ClubExporter.ExportResult(Collections.nCopies(3, Map.of())));
            phases.clear();
            fixture.service.loadAll(123, 1530, null);
            assertThat(phases).noneMatch(phase -> phase.contains(contracts) || phase.contains(awards) || phase.contains(finances));
        }
        var saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(fixture.writer, org.mockito.Mockito.times(2)).saveMetadata(saved.capture());
        assertThat((Iterable<LoadMetadataEntity>) saved.getAllValues().getFirst())
                .anyMatch(row -> row.getKey().equals("optional_data_warnings") && row.getValue().equals(contracts + " | " + awards + " | " + finances));
        assertThat((Iterable<LoadMetadataEntity>) saved.getAllValues().getLast())
                .anyMatch(row -> row.getKey().equals("optional_data_warnings") && row.getValue().isEmpty());
    }

    @Test
    void optionalWarningMetadataIsBoundedWithoutDiscardingEarlierWarnings() throws Exception {
        var fixture = new Fixture();
        var normal = peopleResult(1, 1);
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(new PeopleExporter.ExportResult(
                normal.players(), normal.staff(), normal.diagnostics(), normal.detectedProcessors(), normal.selectedWorkers(),
                normal.slotCount(), normal.elapsedMillis(), normal.slowestWorkerMillis(), List.of("First warning", "x".repeat(2048))));
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenReturn(new ClubExporter.ExportResult(List.of(Map.of())));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null)).thenReturn(new CompetitionExporter.ExportResult(List.of(Map.of())));
        fixture.service.loadAll(123, 1530, null);
        var saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(fixture.writer).saveMetadata(saved.capture());
        var metadata = (Iterable<LoadMetadataEntity>) saved.getValue();
        var warnings = java.util.stream.StreamSupport.stream(metadata.spliterator(), false)
                .filter(row -> row.getKey().equals("optional_data_warnings")).findFirst().orElseThrow().getValue();
        assertThat(warnings).startsWith("First warning | ").hasSizeLessThanOrEqualTo(1024).endsWith("Further warnings omitted");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void fixtureFailureLoadsWorldDataAndKeepsManagedClubDetection(boolean ioFailure) throws Exception {
        var fixture = new Fixture();
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(2, 1));
        when(fixture.clubs.exportAllClubs(123, 1530, null))
                .thenReturn(new ClubExporter.ExportResult(Collections.nCopies(3, Map.of())));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(Collections.nCopies(4, Map.of())));
        Exception failure = ioFailure ? new IOException("Fixture read failed") : new IllegalStateException("Fixture read failed");
        when(fixture.fixtures.exportManagedClubFixtures(123, 1530, null)).thenThrow(failure);

        var result = fixture.service.loadAll(123, 1530, null);

        assertThat(result.players()).isEqualTo(2);
        assertThat(result.staff()).isEqualTo(1);
        assertThat(result.clubs()).isEqualTo(3);
        assertThat(result.competitions()).isEqualTo(4);
        verify(fixture.writer).savePlayers(any(), any());
        verify(fixture.writer).saveStaff(any(), any());
        verify(fixture.writer).saveFixtures(new com.github.fmaiassistent.exporter.FixtureExporter.ExportResult(
                List.of(), "2033-06-10", null, "Fixture read failed"), Map.of());
        verify(fixture.managedClubs).detectManagers(123, 1530, null);
        verify(fixture.managedClubs, never()).unavailable(any());
        var saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(fixture.writer).saveMetadata(saved.capture());
        assertThat((Iterable<LoadMetadataEntity>) saved.getValue())
                .anyMatch(row -> row.getKey().equals("fixtures_failure") && row.getValue().equals("Fixture read failed"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "UEFA coefficient read failed"})
    void coefficientWarningsAreSavedAlongsideSuccessfulWorldData(String failure) throws Exception {
        var fixture = new Fixture();
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(2, 1));
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenReturn(new ClubExporter.ExportResult(
                Collections.nCopies(3, Map.of()), List.of(), null, null, failure.isEmpty() ? null : failure));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(Collections.nCopies(4, Map.of())));
        var result = fixture.service.loadAll(123, 1530, null);
        assertThat(result.players()).isEqualTo(2);
        assertThat(result.staff()).isEqualTo(1);
        assertThat(result.clubs()).isEqualTo(3);
        verify(fixture.writer).savePlayers(any(), any());
        verify(fixture.writer).saveStaff(any(), any());
        var saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(fixture.writer).saveMetadata(saved.capture());
        assertThat((Iterable<LoadMetadataEntity>) saved.getValue())
                .anyMatch(row -> row.getKey().equals("uefa_coefficients_failure") && row.getValue().equals(failure));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void managedClubFailuresDoNotAbortWorldDataAndPublishUnavailableOnlyAfterCommit(boolean fixtureFailure) throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(2, 1));
        when(fixture.clubs.exportAllClubs(123, 1530, null))
                .thenReturn(new ClubExporter.ExportResult(Collections.nCopies(3, Map.of())));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(Collections.nCopies(4, Map.of())));
        var unavailable = ManagedClubContext.unavailable(9, "Manager unreadable");
        when(fixture.managedClubs.unavailable("Manager unreadable")).thenReturn(unavailable);
        if (fixtureFailure) {
            when(fixture.fixtures.exportManagedClubFixtures(123, 1530, null)).thenReturn(
                    new com.github.fmaiassistent.exporter.FixtureExporter.ExportResult(List.of(), "2033-06-10", "Manager unreadable"));
        } else {
            when(fixture.managedClubs.detectManagers(123, 1530, null)).thenThrow(new IOException("Manager unreadable"));
        }

        TransactionSynchronizationManager.initSynchronization();
        try {
            var result = fixture.service.loadAll(123, 1530, null);
            assertThat(result.players()).isEqualTo(2);
            assertThat(result.staff()).isEqualTo(1);
            assertThat(result.clubs()).isEqualTo(3);
            assertThat(result.competitions()).isEqualTo(4);
            verify(fixture.writer).savePlayers(any(), any());
            verify(fixture.writer).saveStaff(any(), any());
            verify(fixture.writer).saveMetadata(anyList());
            verify(fixture.managedClubs, never()).publishManagers(any());
            if (fixtureFailure) verify(fixture.managedClubs, never()).detectManagers(123, 1530, null);
            TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
            verify(fixture.managedClubs).publishManagers(ManagedClubContextService.Selection.single(unavailable));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void unemployedSaveLoadsWorldDataAndPublishesNoManagedClub() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(2, 1));
        when(fixture.clubs.exportAllClubs(123, 1530, null))
                .thenReturn(new ClubExporter.ExportResult(Collections.nCopies(3, Map.of())));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(Collections.nCopies(4, Map.of())));
        ManagedClubContext unemployed = ManagedClubContext.unemployed(8, "Manager", 42L);
        when(fixture.managedClubs.detectManagers(123, 1530, null)).thenReturn(ManagedClubContextService.Selection.single(unemployed));

        var result = fixture.service.loadAll(123, 1530, null);

        assertThat(result.players()).isEqualTo(2);
        assertThat(result.clubs()).isEqualTo(3);
        verify(fixture.writer).saveFixtures(
                new com.github.fmaiassistent.exporter.FixtureExporter.ExportResult(List.of(), "2033-06-10"), Map.of());
        verify(fixture.managedClubs).publishManagers(ManagedClubContextService.Selection.single(unemployed));
        verify(fixture.writer).saveMetadata(anyList());
    }

    @Test void warnsThatUefaCoefficientsAreUnavailableOnlyForImagesWithoutTheirRoot() {
        org.assertj.core.api.Assertions.assertThat(DatabaseLoadAllService.unavailableFeatureWarning(
                com.github.fmaiassistent.memory.NativeModuleProfile.GAME_PASS_SHA256)).hasValueSatisfying(
                warning -> org.assertj.core.api.Assertions.assertThat(warning).contains("UEFA"));
        org.assertj.core.api.Assertions.assertThat(DatabaseLoadAllService.unavailableFeatureWarning(
                com.github.fmaiassistent.memory.NativeModuleProfile.UPDATED_SHA256)).isEmpty();
        org.assertj.core.api.Assertions.assertThat(DatabaseLoadAllService.unavailableFeatureWarning(null)).isEmpty();
    }

    @Test void completesClubCompetitionReferencesBeforePersistenceWithoutReplacingRicherCompetitionRows()throws Exception {
        var fixture=new Fixture();
        when(fixture.people.exportAllPeople(123,1530,null)).thenReturn(peopleResult(1,1));
        when(fixture.clubs.exportAllClubs(123,1530,null)).thenReturn(new ClubExporter.ExportResult(List.of(
                Map.of("_competition_address",0xB000L,"competition","Lower Leagues","gender","female"))));
        when(fixture.competitions.exportAllCompetitions(123,1530,null)).thenReturn(new CompetitionExporter.ExportResult(List.of(
                Map.of("sourceAddress",0xA000L,"name","Complete league","nation","England","reputation",150))));
        when(fixture.writer.saveCompetitions(any())).thenReturn(Map.of(0xA000L,1L,0xB000L,2L));
        when(fixture.writer.saveClubs(any(),any())).thenReturn(Map.of());
        fixture.service.loadAll(123,1530,null);
        var capture=org.mockito.ArgumentCaptor.forClass(CompetitionExporter.ExportResult.class);
        verify(fixture.writer).saveCompetitions(capture.capture());assertThat(capture.getValue().rows()).hasSize(2);
        assertThat(capture.getValue().rows()).anyMatch(r->Long.valueOf(0xB000L).equals(r.get("sourceAddress"))
                &&Boolean.TRUE.equals(r.get("_reference_only"))&&!r.containsKey("nation")&&!r.containsKey("reputation"));
        verify(fixture.writer).saveClubs(any(),org.mockito.ArgumentMatchers.eq(Map.of(0xA000L,1L,0xB000L,2L)));
    }
    @Test
    void rejectsEmptyPeopleWindowBeforeClearingThePreviousSnapshot() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(0, 0));
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenReturn(new ClubExporter.ExportResult(List.of()));
        // Competition contents/date are controls; the live sampler did not capture COMP slots.
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(List.of(Map.of())));

        assertThatThrownBy(() -> {
            var result = fixture.service.loadAll(123, 1530, null);
            assertThat(result.players()).isZero();
            verify(fixture.database).clearAllTables();
        }).isInstanceOf(IOException.class).hasMessageContaining("people registry");
        verify(fixture.database, never()).clearAllTables();
        verify(fixture.writer, never()).saveMetadata(anyList());
        verify(fixture.managedClubs).restoreSelection(fixture.previousSelection);
    }

    @Test
    void extractsIndependentRamTablesConcurrentlyBeforeAtomicPersistence() throws Exception {
        Fixture fixture = new Fixture();
        CountDownLatch readersStarted = new CountDownLatch(4);
        AtomicBoolean databaseCleared = new AtomicBoolean(false);
        List<String> persistenceOrder = Collections.synchronizedList(new ArrayList<>());

        when(fixture.people.exportAllPeople(123, 1530, null)).thenAnswer(invocation -> {
            awaitOtherReaders(readersStarted, databaseCleared);
            return peopleResult(2, 1);
        });
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenAnswer(invocation -> {
            awaitOtherReaders(readersStarted, databaseCleared);
            return new ClubExporter.ExportResult(Collections.nCopies(3, Map.of()));
        });
        when(fixture.competitions.exportAllCompetitions(123, 1530, null)).thenAnswer(invocation -> {
            awaitOtherReaders(readersStarted, databaseCleared);
            return new CompetitionExporter.ExportResult(Collections.nCopies(4, Map.of()));
        });
        when(fixture.fixtures.exportManagedClubFixtures(123, 1530, null)).thenAnswer(invocation -> {
            awaitOtherReaders(readersStarted, databaseCleared);
            return new com.github.fmaiassistent.exporter.FixtureExporter.ExportResult(List.of(), "2033-06-10");
        });
        doAnswer(invocation -> {
            databaseCleared.set(true);
            return null;
        }).when(fixture.database).clearAllTables();
        when(fixture.writer.saveCompetitions(any())).thenAnswer(invocation -> {
            assertThat(databaseCleared).isTrue();
            persistenceOrder.add("competitions");
            return Map.of();
        });
        when(fixture.writer.saveClubs(any(), any())).thenAnswer(invocation -> {
            persistenceOrder.add("clubs");
            return Map.of();
        });
        doAnswer(invocation -> {
            persistenceOrder.add("fixtures");
            return null;
        }).when(fixture.writer).saveFixtures(any(), any());
        doAnswer(invocation -> {
            persistenceOrder.add("players");
            return null;
        }).when(fixture.writer).savePlayers(any(), any());
        doAnswer(invocation -> {
            persistenceOrder.add("staff");
            return null;
        }).when(fixture.writer).saveStaff(any(), any());

        DatabaseLoadAllService.LoadAllResult result = fixture.service.loadAll(123, 1530, null);

        assertThat(readersStarted.getCount()).isZero();
        assertThat(persistenceOrder).containsExactly("competitions", "clubs", "fixtures", "players", "staff");
        assertThat(result.players()).isEqualTo(2);
        assertThat(result.staff()).isEqualTo(1);
        assertThat(result.clubs()).isEqualTo(3);
        assertThat(result.competitions()).isEqualTo(4);
        verify(fixture.writer).saveMetadata(anyList());
        var ordering = org.mockito.Mockito.inOrder(fixture.managedClubs, fixture.database, fixture.writer);
        ordering.verify(fixture.database).clearAllTables();
        ordering.verify(fixture.writer).saveClubs(any(), any());
        ordering.verify(fixture.managedClubs).detectManagers(123, 1530, null);
        ordering.verify(fixture.writer).saveMetadata(anyList());
        ordering.verify(fixture.database).analyzeSnapshot();
    }

    @Test
    void ramFailureDoesNotClearThePreviousSnapshot() throws Exception {
        Fixture fixture = new Fixture();
        IOException failure = new IOException("people RAM unavailable");
        when(fixture.people.exportAllPeople(123, 1530, null)).thenThrow(failure);
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenReturn(new ClubExporter.ExportResult(List.of()));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(List.of()));

        assertThatThrownBy(() -> fixture.service.loadAll(123, 1530, null))
                .isSameAs(failure);

        verify(fixture.database, never()).clearAllTables();
        verify(fixture.managedClubs).restoreSelection(fixture.previousSelection);
    }

    @Test
    void independentTableFailureAlsoPreventsPersistence() throws Exception {
        Fixture fixture = new Fixture();
        IOException failure = new IOException("club RAM unavailable");
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(0, 0));
        when(fixture.clubs.exportAllClubs(123, 1530, null)).thenThrow(failure);
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(List.of()));

        assertThatThrownBy(() -> fixture.service.loadAll(123, 1530, null))
                .isSameAs(failure);

        verify(fixture.database, never()).clearAllTables();
        verify(fixture.managedClubs).restoreSelection(fixture.previousSelection);
    }

    @Test
    void publishesManagedClubOnlyAfterTheSnapshotTransactionCommits() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.people.exportAllPeople(123, 1530, null)).thenReturn(peopleResult(1, 1));
        when(fixture.clubs.exportAllClubs(123, 1530, null))
                .thenReturn(new ClubExporter.ExportResult(List.of(Map.of())));
        when(fixture.competitions.exportAllCompetitions(123, 1530, null))
                .thenReturn(new CompetitionExporter.ExportResult(List.of(Map.of())));
        when(fixture.writer.saveCompetitions(any())).thenReturn(Map.of());
        when(fixture.writer.saveClubs(any(), any())).thenReturn(Map.of());

        TransactionSynchronizationManager.initSynchronization();
        try {
            fixture.service.loadAll(123, 1530, null);

            verify(fixture.managedClubs, never()).publishManagers(any());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(synchronization -> synchronization.afterCommit());
            verify(fixture.managedClubs).publishManagers(fixture.previousSelection);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static void awaitOtherReaders(CountDownLatch readersStarted, AtomicBoolean databaseCleared)
            throws InterruptedException {
        assertThat(databaseCleared).isFalse();
        readersStarted.countDown();
        assertThat(readersStarted.await(2, TimeUnit.SECONDS)).isTrue();
    }

    private static PeopleExporter.ExportResult peopleResult(int players, int staff) {
        return new PeopleExporter.ExportResult(
                new PlayerExporter.ExportResult("2033-06-10", Collections.nCopies(players, Map.of())),
                new StaffExporter.ExportResult("2033-06-10", Collections.nCopies(staff, Map.of())),
                new PeopleExporter.Diagnostics(0, 0, 0, 0, 0, 0, 0, 0),
                16,
                12,
                players + staff,
                1,
                1);
    }

    private static final class Fixture {
        private final ClubDatabaseService clubs = mock(ClubDatabaseService.class);
        private final CompetitionDatabaseService competitions = mock(CompetitionDatabaseService.class);
        private final PeopleExporter people = mock(PeopleExporter.class);
        private final com.github.fmaiassistent.exporter.FixtureExporter fixtures =
                mock(com.github.fmaiassistent.exporter.FixtureExporter.class);
        private final DatabaseService database = mock(DatabaseService.class);
        private final SnapshotDatabaseWriter writer = mock(SnapshotDatabaseWriter.class);
        private final ManagedClubContextService managedClubs = mock(ManagedClubContextService.class);

        private final ManagedClubContext previousContext = ManagedClubContext.notLoaded(7);
        private final ManagedClubContextService.Selection previousSelection = ManagedClubContextService.Selection.single(previousContext);
        private final DatabaseLoadAllService service;

        private Fixture() throws IOException {
            when(managedClubs.selection()).thenReturn(previousSelection);
            when(managedClubs.detectManagers(123, 1530, null)).thenReturn(previousSelection);

            when(fixtures.exportManagedClubFixtures(123, 1530, null))
                    .thenReturn(new com.github.fmaiassistent.exporter.FixtureExporter.ExportResult(
                            List.of(), "2033-06-10"));
            service = new DatabaseLoadAllService(
                    clubs, competitions, people, fixtures, database, writer, managedClubs);
        }
    }
}
