package com.github.fmaiassistent.service;

import com.github.fmaiassistent.config.JCacheConfiguration;
import com.github.fmaiassistent.exporter.ClubExporter;
import com.github.fmaiassistent.exporter.ContractStream;
import com.github.fmaiassistent.exporter.CompetitionExporter;
import com.github.fmaiassistent.exporter.FixtureExporter;
import com.github.fmaiassistent.exporter.PeopleExporter;
import com.github.fmaiassistent.exporter.PlayerExporter;
import com.github.fmaiassistent.exporter.PlayerSnapshotValidator;
import com.github.fmaiassistent.exporter.StaffExporter;
import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.linux.ProcessInfo;
import com.github.fmaiassistent.managedclub.ManagedClubContextService;
import com.github.fmaiassistent.memory.ProcessReaders;
import com.github.fmaiassistent.repository.DatabaseService;
import com.github.fmaiassistent.domain.entity.LoadMetadataEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

@Service
public class DatabaseLoadAllService {
    private static final Logger log = LoggerFactory.getLogger(DatabaseLoadAllService.class);
    private static final Duration RAM_READ_TIMEOUT = Duration.ofMinutes(2);
    private static final Duration EXECUTOR_SHUTDOWN_TIMEOUT = Duration.ofSeconds(5);
    private final ClubDatabaseService clubs;
    private final CompetitionDatabaseService competitions;
    private final PeopleExporter peopleExporter;
    private final FixtureExporter fixtureExporter;
    private final DatabaseService databaseService;
    private final SnapshotDatabaseWriter snapshotWriter;
    private final ManagedClubContextService managedClubContexts;
    private final AtomicReference<Consumer<String>> phaseListener = new AtomicReference<>();
    private final AtomicReference<String> warningPrefix = new AtomicReference<>();

    public DatabaseLoadAllService(
            ClubDatabaseService clubs,
            CompetitionDatabaseService competitions,
            PeopleExporter peopleExporter,
            FixtureExporter fixtureExporter,
            DatabaseService databaseService,
            SnapshotDatabaseWriter snapshotWriter,
            ManagedClubContextService managedClubContexts) {
        this.clubs = clubs;
        this.competitions = competitions;
        this.peopleExporter = peopleExporter;
        this.fixtureExporter = fixtureExporter;
        this.databaseService = databaseService;
        this.snapshotWriter = snapshotWriter;
        this.managedClubContexts = managedClubContexts;
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = JCacheConfiguration.NATIONS_CACHE, allEntries = true),
            @CacheEvict(cacheNames = JCacheConfiguration.COMPETITIONS_CACHE, allEntries = true),
            @CacheEvict(cacheNames = JCacheConfiguration.COMPETITION_GENDERS_CACHE, allEntries = true),
            @CacheEvict(cacheNames = JCacheConfiguration.CLUB_NAMES_CACHE, allEntries = true)
    })
    @Transactional(rollbackFor = Exception.class)
    public LoadAllResult loadAll(Integer pid, int build, Long gamePluginBase) throws IOException {
        ManagedClubContextService.Selection previousContext = managedClubContexts.selection();
        try {
            int resolvedPid = pid == null ? detectFmPid() : pid;
            warningPrefix.set(null);
            RunningImage image = runningImage(resolvedPid, build, gamePluginBase);
            PlayerRecordLayouts.LayoutMatch layoutMatch =
                    PlayerRecordLayouts.resolve(java.nio.file.Path.of(System.getProperty("user.home")), image.profile());
            peopleExporter.setRecordLayout(layoutMatch.layouts().players());
            peopleExporter.setStaffRecordLayout(layoutMatch.layouts().staff());
            clubs.setRecordLayout(layoutMatch.layouts().clubs());
            competitions.setRecordLayout(layoutMatch.layouts().competitions());
            if (!layoutMatch.knownBuild()) {
                String installed = layoutMatch.installedBuildId() < 0
                        ? "unknown"
                        : String.valueOf(layoutMatch.installedBuildId());
                log.warn("FM27 Steam build {} is not in the known memory-layout registry; "
                        + "continuing with the last known record layouts", installed);
                warningPrefix.set("Unknown FM27 build " + installed + " - using last known memory layout");
            }
            unavailableFeatureWarning(image.profile()).ifPresent(warning -> {
                log.warn("{}", warning);
                warningPrefix.updateAndGet(previous -> previous == null ? warning : previous + " | " + warning);
            });
            reportPhase("Reading FM27 memory");
            ContractStream stream = image.peopleSlots() >= Long.getLong("fmaiassistent.contracts.streamingThreshold", 0L)
                    && TransactionSynchronizationManager.isActualTransactionActive() ? new ContractStream() : null;
            RamSnapshot ram = com.github.fmaiassistent.memory.FmMemoryAccess.exclusive(
                    () -> readRamInParallel(resolvedPid, build, gamePluginBase, stream,
                            com.github.fmaiassistent.exporter.CaptureBudget.scaledTimeout(RAM_READ_TIMEOUT, image.peopleSlots())));
            String optionalDataWarnings = String.join(" | ", ram.warnings());
            if (optionalDataWarnings.length() > 1024) {
                optionalDataWarnings = optionalDataWarnings.substring(0, 995) + " | Further warnings omitted";
            }
            if (!optionalDataWarnings.isBlank()) {
                String warning = optionalDataWarnings;
                warningPrefix.updateAndGet(previous -> previous == null || previous.isBlank()
                        ? warning : previous + " | " + warning);
                log.warn("FM27 data loaded with unavailable optional data: {}", warning);
            }
            if (ram.peopleSlots() <= 0) {
                throw new IOException("FM27 people registry is empty; wait until the save has finished loading");
            }
            reportPhase("Validating player data");
            PlayerSnapshotValidator.validate(ram.players().rows(), ram.peopleSlots(), ram.players().gameDate());
            reportPhase("Validating staff data");
            PlayerSnapshotValidator.validateStaff(
                    ram.staff().rows(), ram.staff().gameDate(), ram.players().rows().size());
            reportPhase("Validating club data");
            PlayerSnapshotValidator.validateClubs(ram.clubs().rows(), ram.players().rows().size());
            PlayerSnapshotValidator.validateCompetitions(
                    ram.competitions().rows(), ram.players().rows().size());
            // Finish metadata scans before writing. Each export can be reclaimed after its last write.
            boolean staged = stream != null && stream.ready();
            String gameDate = ram.players().gameDate();
            String managerFailure = ram.fixtures().managedClubFailure();
            String snapshotId = UUID.randomUUID().toString();
            long playerCount = ram.players().rows().size();
            long staffCount = ram.staff().rows().size();
            long clubCount = ram.clubs().rows().size();
            long competitionCount = ram.competitions().rows().size();
            PeopleExporter.Diagnostics peopleDiagnostics = ram.peopleDiagnostics();
            String loadedAt = OffsetDateTime.now().toString();
            List<LoadMetadataEntity> snapshotMetadata = new java.util.ArrayList<>(List.of(
                    new LoadMetadataEntity("snapshot_id", snapshotId),
                    new LoadMetadataEntity("fm_pid", String.valueOf(resolvedPid)),
                    new LoadMetadataEntity("fm_build", String.valueOf(build)),
                    new LoadMetadataEntity("record_layout_known", String.valueOf(layoutMatch.knownBuild())),
                    new LoadMetadataEntity("steam_build_id", layoutMatch.installedBuildId() < 0
                            ? ""
                            : String.valueOf(layoutMatch.installedBuildId())),
                    new LoadMetadataEntity("players_count", String.valueOf(playerCount)),
                    new LoadMetadataEntity("contract_profile", ram.players().rows().stream()
                            .map(row -> row.get("_contract_profile")).filter(java.util.Objects::nonNull)
                            .map(String::valueOf).findFirst().orElse("NOT_CAPTURED")),
                    new LoadMetadataEntity("contracts_count", String.valueOf(staged ? stream.playerCount() : ram.players().rows().stream()
                            .map(row -> row.get("_contracts")).filter(List.class::isInstance)
                            .map(List.class::cast).mapToLong(List::size).sum())),
                    new LoadMetadataEntity("staff_contracts_count", String.valueOf(staged ? stream.staffCount() : ram.staff().rows().stream()
                            .map(row -> row.get("_contracts")).filter(List.class::isInstance)
                            .map(List.class::cast).mapToLong(List::size).sum())),
                    new LoadMetadataEntity("future_contracts_count", String.valueOf(staged ? stream.futureCount() : java.util.stream.Stream.concat(
                            ram.players().rows().stream(),ram.staff().rows().stream())
                            .map(row->row.get("_future_contracts")).filter(List.class::isInstance)
                            .map(List.class::cast).mapToLong(List::size).sum())),
                    new LoadMetadataEntity("future_contracts_partial_owner_count",String.valueOf(java.util.stream.Stream.concat(
                            ram.players().rows().stream(),ram.staff().rows().stream())
                            .filter(row->"PARTIAL".equals(row.get("_future_transfer_profile"))).count())),
                    new LoadMetadataEntity("staff_count", String.valueOf(staffCount)),
                    new LoadMetadataEntity("clubs_count", String.valueOf(clubCount)),
                    new LoadMetadataEntity("native_club_records_count",String.valueOf(ram.clubs().nativeRecords().size())),
                    new LoadMetadataEntity("native_club_identity_profile",ram.clubs().identityProfile()==null?"UNSUPPORTED_OR_UNAVAILABLE":ram.clubs().identityProfile()),
                    new LoadMetadataEntity("uefa_coefficients_failure", ram.clubs().coefficientFailure()==null ? ""
                            : ram.clubs().coefficientFailure().substring(0, Math.min(768, ram.clubs().coefficientFailure().length()))),
                    new LoadMetadataEntity("competitions_count", String.valueOf(competitionCount)),
                    new LoadMetadataEntity("competitions_reference_only_count",String.valueOf(ram.competitions().rows().stream()
                            .filter(row->Boolean.TRUE.equals(row.get("_reference_only"))).count())),
                    new LoadMetadataEntity("fixtures_count", String.valueOf(ram.fixtures().rows().size())),
                    new LoadMetadataEntity("fixtures_failure", ram.fixtures().fixtureFailure()==null ? ""
                            : ram.fixtures().fixtureFailure().substring(0, Math.min(768, ram.fixtures().fixtureFailure().length()))),
                    new LoadMetadataEntity("optional_data_warnings", optionalDataWarnings),
                    new LoadMetadataEntity("quality_players_missing_age",
                            String.valueOf(countMissing(ram.players().rows(), "age"))),
                    new LoadMetadataEntity("quality_players_missing_asking_price",
                            String.valueOf(countMissing(ram.players().rows(), "asking_price"))),
                    new LoadMetadataEntity("quality_players_missing_ca",
                            String.valueOf(countMissing(ram.players().rows(), "ca"))),
                    new LoadMetadataEntity("quality_players_missing_pa",
                            String.valueOf(countMissing(ram.players().rows(), "pa"))),
                    new LoadMetadataEntity("quality_people_invalid_blocks",
                            String.valueOf(peopleDiagnostics.invalidBlocks())),
                    new LoadMetadataEntity("quality_people_malformed_pointers",
                            String.valueOf(peopleDiagnostics.malformedPointers())),
                    new LoadMetadataEntity("quality_people_unreadable",
                            String.valueOf(peopleDiagnostics.unreadable())),
                    new LoadMetadataEntity("people_slots", String.valueOf(ram.peopleSlots())),
                    new LoadMetadataEntity("people_workers", String.valueOf(ram.peopleWorkers())),
                    new LoadMetadataEntity("people_extraction_ms", String.valueOf(ram.peopleElapsedMillis())),
                    new LoadMetadataEntity("game_date", ram.players().gameDate()),
                    new LoadMetadataEntity("loaded_at", loadedAt),
                    new LoadMetadataEntity("clubs_loaded_at", loadedAt),
                    new LoadMetadataEntity("competitions_loaded_at", loadedAt)));
            var competitionsExport = ram.competitions();
            var clubsExport = ram.clubs();
            var fixturesExport = ram.fixtures();
            var playersExport = ram.players();
            var staffExport = ram.staff();
            long persistenceStarted = System.nanoTime();
            logAfterCommit(persistenceStarted);
            long stepStarted = System.nanoTime();
            reportPhase("Clearing local database");
            databaseService.clearAllTables();
            log.info("FM27 database clear completed in {} ms", elapsedMillis(stepStarted));
            stepStarted = System.nanoTime();
            reportPhase("Saving competitions");
            Map<Long, Long> competitionIds = snapshotWriter.saveCompetitions(competitionsExport);
            log.info("FM27 competition persistence completed in {} ms", elapsedMillis(stepStarted));
            stepStarted = System.nanoTime();
            reportPhase("Saving clubs");
            Map<Long, Long> clubIds = snapshotWriter.saveClubs(clubsExport, competitionIds);
            log.info("FM27 club persistence completed in {} ms", elapsedMillis(stepStarted));
            stepStarted = System.nanoTime();
            reportPhase("Saving fixtures");
            snapshotWriter.saveFixtures(fixturesExport, clubIds);
            log.info("FM27 fixture persistence completed in {} ms", elapsedMillis(stepStarted));
            stepStarted = System.nanoTime();
            reportPhase("Saving players");
            if (staged) snapshotWriter.savePlayers(playersExport, clubIds, true);
            else snapshotWriter.savePlayers(playersExport, clubIds);
            log.info("FM27 player persistence completed in {} ms", elapsedMillis(stepStarted));
            stepStarted = System.nanoTime();
            reportPhase("Saving staff");
            if (staged) snapshotWriter.saveStaff(staffExport, clubIds, true);
            else snapshotWriter.saveStaff(staffExport, clubIds);
            log.info("FM27 staff persistence completed in {} ms", elapsedMillis(stepStarted));
            if (staged) {
                reportPhase("Saving contracts");
                stepStarted = System.nanoTime();
                snapshotWriter.publishContracts(stream.playerCount() + stream.staffCount() + stream.futureCount());
                log.info("FM27 contract persistence completed in {} ms", elapsedMillis(stepStarted));
            }
            long managerDetectionStarted = System.nanoTime();
            reportPhase("Detecting managed club");
            ManagedClubContextService.Selection detectedManagedClub;
            try {
                if (managerFailure != null) {
                    detectedManagedClub = ManagedClubContextService.Selection.single(managedClubContexts.unavailable(managerFailure));
                    log.warn("FM27 data loaded, but managed-club detection failed: {}", managerFailure);
                } else {
                    detectedManagedClub = managedClubContexts.detectManagers(resolvedPid, build, gamePluginBase);
                }
            } catch (IOException | RuntimeException exception) {
                String message = exception.getMessage() == null || exception.getMessage().isBlank()
                        ? "The managed club could not be detected from FM27 RAM"
                        : exception.getMessage();
                detectedManagedClub = ManagedClubContextService.Selection.single(managedClubContexts.unavailable(message));
                log.warn("FM27 data loaded, but the current managed club could not be detected: {}", message);
            }
            log.info("FM27 managed-club finalization completed in {} ms", elapsedMillis(managerDetectionStarted));
            publishManagedClubAfterCommit(detectedManagedClub);
            stepStarted = System.nanoTime();
            reportPhase("Saving snapshot");
            if (detectedManagedClub.current().managerUniqueId() != null) {
                snapshotMetadata.add(new LoadMetadataEntity(
                        "manager_unique_id", String.valueOf(detectedManagedClub.current().managerUniqueId())));
            }
            if (detectedManagedClub.current().careerKey() != null) {
                snapshotMetadata.add(new LoadMetadataEntity("career_key", detectedManagedClub.current().careerKey()));
            }
            snapshotWriter.saveMetadata(snapshotMetadata);
            log.info("FM27 snapshot metadata persistence completed in {} ms", elapsedMillis(stepStarted));
            stepStarted = System.nanoTime();
            reportPhase("Finalizing snapshot");
            databaseService.analyzeSnapshot();
            log.info("FM27 query statistics refreshed in {} ms", elapsedMillis(stepStarted));
            log.info("FM27 database replacement and finalization prepared for commit in {} ms",
                    elapsedMillis(persistenceStarted));
            return new LoadAllResult(
                    resolvedPid,
                    gameDate,
                    playerCount,
                    staffCount,
                    clubCount,
                    competitionCount,
                    snapshotId);
        } catch (IOException | RuntimeException exception) {
            managedClubContexts.restoreSelection(previousContext);
            throw exception;
        }
    }

    /**
     * Receives human-readable load phases while {@link #loadAll} runs.
     * Used by the UI to show progress. A {@code null} listener clears reporting.
     * Only one refresh runs at a time, so a single listener slot is sufficient.
     */
    public void setPhaseListener(Consumer<String> listener) {
        if (listener == null) {
            phaseListener.set(null);
        } else {
            phaseListener.set(listener);
        }
    }

    private void reportPhase(String phase) {
        Consumer<String> listener = phaseListener.get();
        if (listener != null) {
            String prefix = warningPrefix.get();
            listener.accept(prefix == null ? phase : prefix + " | " + phase);
        }
    }

    public int detectFmPid() throws IOException {
        return ProcessReaders.findProcesses("fm.exe").stream()
                .max(Comparator.comparingInt(DatabaseLoadAllService::processScore))
                .filter(process -> processScore(process) > 0)
                .map(ProcessInfo::pid)
                .orElseThrow(() -> new IllegalStateException(
                        "Football Manager 2027 (fm.exe) was not found. Start FM27 and load your save "
                                + "on this computer, then select Load data again."));
    }

    private RamSnapshot readRamInParallel(int pid, int build, Long gamePluginBase, ContractStream stream, Duration timeout) throws IOException {
        long started = System.nanoTime();
        long deadline = System.nanoTime() + timeout.toNanos();
        String gameDateBefore = liveGameDate(pid, build, gamePluginBase);
        ExecutorService executor = Executors.newFixedThreadPool(
                4, Thread.ofPlatform().name("fm-ram-loader-", 0).factory());
        Future<PeopleExporter.ExportResult> peopleFuture = executor.submit(
                () -> timedRamRead("people", () -> stream == null
                        ? peopleExporter.exportAllPeople(pid, build, gamePluginBase)
                        : peopleExporter.exportForSnapshot(pid, build, gamePluginBase, stream)));
        Future<ClubExporter.ExportResult> clubFuture = executor.submit(
                () -> timedRamRead("clubs", () -> clubs.exportAllClubs(pid, build, gamePluginBase)));
        Future<CompetitionExporter.ExportResult> competitionFuture = executor.submit(
                () -> timedRamRead("competitions", () -> competitions.exportAllCompetitions(pid, build, gamePluginBase)));
        Future<FixtureExporter.ExportResult> fixtureFuture = executor.submit(
                () -> timedRamRead("fixtures", () -> fixtureExporter.exportManagedClubFixtures(pid, build, gamePluginBase)));
        List<Future<?>> futures = List.of(peopleFuture, clubFuture, competitionFuture, fixtureFuture);
        try {
            reportPhase("Reading players and staff");
            if (stream != null) drainContracts(stream, peopleFuture, deadline);
            PeopleExporter.ExportResult people = await(peopleFuture, "people", deadline, timeout);
            reportPhase("Reading clubs");
            ClubExporter.ExportResult clubs = await(clubFuture, "clubs", deadline, timeout);
            reportPhase("Reading competitions");
            CompetitionExporter.ExportResult competitions = await(competitionFuture, "competitions", deadline, timeout);
            competitions=CompetitionExporter.withClubReferences(competitions,clubs);
            reportPhase("Reading fixtures");
            FixtureExporter.ExportResult fixtures;
            try {
                fixtures = await(fixtureFuture, "fixtures", deadline, timeout);
            } catch (IOException | RuntimeException failure) {
                if (Thread.currentThread().isInterrupted()) throw failure;
                String reason = failure.getMessage();
                if (reason == null || reason.isBlank()) reason = "Fixture extraction failed";
                log.warn("FM27 world data loaded, but fixture extraction failed: {}", reason);
                fixtures = new FixtureExporter.ExportResult(List.of(), people.players().gameDate(), null, reason);
            }
            RamSnapshot snapshot = new RamSnapshot(
                    people.players(),
                    people.staff(),
                    clubs,
                    competitions,
                    fixtures,
                    people.diagnostics(),
                    people.slotCount(),
                    people.selectedWorkers(),
                    people.elapsedMillis(),
                    java.util.stream.Stream.of(people.warnings(), clubs.warnings())
                            .filter(java.util.Objects::nonNull)
                            .flatMap(List::stream)
                            .filter(warning -> warning != null && !warning.isBlank())
                            .distinct()
                            .toList());
            validateCoherentGameDate(
                    gameDateBefore,
                    people.players().gameDate(),
                    people.staff().gameDate(),
                    fixtures.gameDate(),
                    liveGameDate(pid, build, gamePluginBase));
            log.info("Parallel FM27 RAM extraction completed in {} ms", elapsedMillis(started));
            return snapshot;
        } catch (IOException | RuntimeException exception) {
            futures.forEach(future -> future.cancel(true));
            throw exception;
        } finally {
            executor.shutdownNow();
            try {
                if (!executor.awaitTermination(EXECUTOR_SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                    log.warn("FM27 RAM extraction workers did not terminate within {} ms",
                            EXECUTOR_SHUTDOWN_TIMEOUT.toMillis());
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static <T> T timedRamRead(String dataType, IoSupplier<T> reader) throws IOException {
        long started = System.nanoTime();
        try {
            T result = reader.get();
            log.info("FM27 {} RAM extraction completed in {} ms", dataType, elapsedMillis(started));
            return result;
        } catch (IOException | RuntimeException exception) {
            log.warn("FM27 {} RAM extraction failed after {} ms: {}",
                    dataType, elapsedMillis(started), exception.getMessage());
            throw exception;
        }
    }

    private void drainContracts(ContractStream stream, Future<?> producer, long deadline) throws IOException {
        long nextId = 1;
        try {
            while (!producer.isDone() || stream.hasBatches()) {
                if (System.nanoTime() >= deadline) throw new IOException("Timed out staging FM27 contracts");
                var batch = stream.poll();
                if (batch == null) continue;
                snapshotWriter.stageContracts(batch, nextId);
                nextId += batch.size();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted staging FM27 contracts", interrupted);
        }
    }

    private static <T> T await(Future<T> future, String dataType, long deadline, Duration timeout) throws IOException {
        try {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                throw new TimeoutException();
            }
            return future.get(remaining, TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading FM27 " + dataType + " data", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException ioException) {
                throw ioException;
            }
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IOException("Could not read FM27 " + dataType + " data", cause);
        } catch (TimeoutException exception) {
            future.cancel(true);
            throw new IOException("Timed out while reading FM27 " + dataType + " data after "
                    + timeout.toSeconds() + " seconds", exception);
        }
    }

    /** Data a verified image cannot provide yet, so an empty list is not mistaken for "none". */
    static java.util.Optional<String> unavailableFeatureWarning(String moduleProfile) {
        if (!com.github.fmaiassistent.memory.NativeModuleProfile.supported(moduleProfile)
                || com.github.fmaiassistent.memory.ClubUefaCoefficientLayout.forModuleIfMapped(moduleProfile).isPresent()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of("UEFA club coefficients are not yet verified for this FM27 build and stay unavailable");
    }

    /** Exact image identity and people-registry size; both are optional hints for the load. */
    private record RunningImage(String profile, long peopleSlots) { }

    private static RunningImage runningImage(int pid, int build, Long gamePluginBase) {
        try (var reader = ProcessReaders.open(pid)) {
            long base = gamePluginBase == null ? FmOffsets.findGamePluginBase(reader) : gamePluginBase;
            String profile = FmOffsets.moduleProfile(reader, base);
            long slots;
            try {
                slots = FmOffsets.peopleBounds(reader, build, base).count();
            } catch (IOException | RuntimeException unavailable) {
                slots = 0;
            }
            return new RunningImage(profile, slots);
        } catch (IOException | RuntimeException exception) {
            log.debug("Could not identify the FM27 game_plugin.dll image: {}", exception.getMessage());
            return new RunningImage(null, 0);
        }
    }

    private static String liveGameDate(int pid, int build, Long gamePluginBase) {
        try (var reader = ProcessReaders.open(pid)) {
            return new com.github.fmaiassistent.linux.GameDateFinder()
                    .find(reader, 0, build, gamePluginBase)
                    .map(java.time.LocalDate::toString)
                    .orElse(null);
        } catch (IOException | RuntimeException exception) {
            log.debug("Could not probe FM27 game date for snapshot coherence: {}", exception.getMessage());
            return null;
        }
    }

    private static void validateCoherentGameDate(String... dates) throws IOException {
        List<String> observed = java.util.Arrays.stream(dates)
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .toList();
        if (observed.size() > 1) {
            throw new IOException("FM27 game date changed during RAM extraction: " + observed);
        }
    }

    private static long elapsedMillis(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    private static long countMissing(List<Map<String, Object>> rows, String field) {
        return rows.stream().filter(row -> row.get(field) == null).count();
    }

    private static void logAfterCommit(long started) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.info("FM27 database replacement and finalization committed in {} ms", elapsedMillis(started));
            }
        });
    }

    private void publishManagedClubAfterCommit(ManagedClubContextService.Selection context) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            managedClubContexts.publishManagers(context);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                managedClubContexts.publishManagers(context);
            }
        });
    }

    private static int processScore(ProcessInfo process) {
        String name = process.name().toLowerCase();
        String cmdline = process.cmdline().toLowerCase();
        int score = 0;
        if ("fm.exe".equals(name)) {
            score += 100;
        }
        if (cmdline.contains("football manager 27")) {
            score += 50;
        }
        if (cmdline.endsWith("fm.exe") || cmdline.endsWith("fm.exe\"")) {
            score += 25;
        }
        if (cmdline.contains("proton") || cmdline.contains("steamlaunch") || cmdline.contains("reaper")
                || cmdline.contains("bwrap") || cmdline.contains("steam.exe")) {
            score -= 100;
        }
        return score;
    }

    @FunctionalInterface
    private interface IoSupplier<T> {
        T get() throws IOException;
    }

    private record RamSnapshot(
            PlayerExporter.ExportResult players,
            StaffExporter.ExportResult staff,
            ClubExporter.ExportResult clubs,
            CompetitionExporter.ExportResult competitions,
            FixtureExporter.ExportResult fixtures,
            PeopleExporter.Diagnostics peopleDiagnostics,
            int peopleSlots,
            int peopleWorkers,
            long peopleElapsedMillis,
            List<String> warnings) {
        private RamSnapshot {
            warnings = List.copyOf(warnings);
        }
    }

    public record LoadAllResult(
            int pid,
            String gameDate,
            long players,
            long staff,
            long clubs,
            long competitions,
            String snapshotId) {
        public static int defaultBuild() {
            return FmOffsets.DEFAULT_BUILD;
        }
    }
}
