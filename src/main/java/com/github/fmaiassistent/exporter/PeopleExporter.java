package com.github.fmaiassistent.exporter;

import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.linux.GameDateFinder;
import com.github.fmaiassistent.memory.PlayerRecordLayout;
import com.github.fmaiassistent.memory.PersonIdentityLayout;
import com.github.fmaiassistent.memory.ProcessMemoryReader;
import com.github.fmaiassistent.memory.ProcessReaders;
import com.github.fmaiassistent.memory.StaffRecordLayout;
import com.github.fmaiassistent.memory.ContractRecordLayout;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

/**
 * Reads FM's shared people pointer table once and decodes its player and staff
 * records in bounded, worker-local batches.
 */
@Component
public class PeopleExporter {
    static final int CHUNK_SIZE = 4_096;
    static final int SMALL_TABLE_SLOT_LIMIT = 10_000;
    static final int MAX_WORKERS = 12;
    static final long SCAN_TIMEOUT_SECONDS = 90;

    private static final Logger log = LoggerFactory.getLogger(PeopleExporter.class);
    private static final Comparator<Map<String, Object>> STAFF_NAME_ORDER =
            Comparator.comparing(row -> String.valueOf(row.get("name")), String.CASE_INSENSITIVE_ORDER);

    private final ReaderFactory readers;
    private final IntSupplier availableProcessors;
    private final PersonIdentityLayout identityLayout;
    private final PersonIdentityLayout.Subtypes subtypeLayout;
    private PlayerRecordLayout recordLayout = PlayerRecordLayout.current();
    private StaffRecordLayout staffRecordLayout = StaffRecordLayout.current();

    public PeopleExporter() {
        this(ProcessReaders::open, () -> Runtime.getRuntime().availableProcessors());
    }

    PeopleExporter(ReaderFactory readers, IntSupplier availableProcessors) {
        this(readers, availableProcessors, PersonIdentityLayout.current());
    }

    PeopleExporter(ReaderFactory readers, IntSupplier availableProcessors, PersonIdentityLayout identityLayout) {
        this(readers, availableProcessors, identityLayout, PersonIdentityLayout.currentSubtypes());
    }

    PeopleExporter(ReaderFactory readers, IntSupplier availableProcessors, PersonIdentityLayout identityLayout,
                   PersonIdentityLayout.Subtypes subtypeLayout) {
        this.readers = readers;
        this.availableProcessors = availableProcessors;
        this.identityLayout = identityLayout;
        this.subtypeLayout = subtypeLayout;
    }

    /**
     * Player record layout for the next export. Set once per load before the
     * parallel read starts; safe because only one refresh runs at a time.
     */
    public void setRecordLayout(PlayerRecordLayout recordLayout) {
        this.recordLayout = recordLayout;
    }

    /**
     * Staff record layout for the next export. Set once per load before the
     * parallel read starts; safe because only one refresh runs at a time.
     */
    public void setStaffRecordLayout(StaffRecordLayout staffRecordLayout) {
        this.staffRecordLayout = staffRecordLayout;
    }

    public ExportResult exportAllPeople(int pid, int build, Long gamePluginBase) throws IOException {
        return export(pid, build, gamePluginBase, ExportMode.COMBINED, null, null);
    }

    /** Snapshot-only path. The caller drains contracts concurrently on its own transaction. */
    public ExportResult exportForSnapshot(int pid, int build, Long gamePluginBase, ContractStream stream) throws IOException {
        return export(pid, build, gamePluginBase, ExportMode.COMBINED, null, stream);
    }

    public PlayerExporter.ExportResult exportAllPlayers(int pid, int build, Long gamePluginBase) throws IOException {
        return export(pid, build, gamePluginBase, ExportMode.PLAYERS, null, null).players();
    }

    public StaffExporter.ExportResult exportAllStaff(int pid, int build, Long gamePluginBase) throws IOException {
        return export(pid, build, gamePluginBase, ExportMode.STAFF, null, null).staff();
    }

    ExportResult exportAllPeople(int pid, int build, Long gamePluginBase, int workers) throws IOException {
        if (workers < 1) {
            throw new IllegalArgumentException("workers must be positive");
        }
        return export(pid, build, gamePluginBase, ExportMode.COMBINED, workers, null);
    }

    private ExportResult export(
            int pid,
            int build,
            Long gamePluginBase,
            ExportMode mode,
            Integer forcedWorkers, ContractStream stream) throws IOException {
        long started = System.nanoTime();
        int processors = Math.max(1, availableProcessors.getAsInt());
        try (ProcessMemoryReader coordinator = readers.open(pid)) {
            FmOffsets.Bounds bounds = FmOffsets.peopleBounds(coordinator, build, gamePluginBase);
            PointerTable table = PointerTable.read(coordinator, bounds, "People");
            int slotCount = table.size();
            byte[] pointerTable = table.bytes();
            int workers = forcedWorkers == null
                    ? selectedWorkerCount(processors, slotCount)
                    : Math.min(forcedWorkers, Math.max(1, slotCount));
            LocalDate gameDate = new GameDateFinder()
                    .find(coordinator, 0, build, gamePluginBase)
                    .orElse(null);
            StaffNativeLayout staffNative = mode.includesStaff() ? staffNativeLayout(coordinator, gamePluginBase) : null;
            ScanResult scan = scanPointerTable(pid, pointerTable, mode, workers, gameDate, staffNative);
            List<Map<String, Object>> contractOwners = new ArrayList<>(scan.playerRows().size() + scan.staffRows().size());
            // Assign final one-based database IDs before staging. Keep duplicate staff under
            // the same identity and registry checks even though only one row will be saved.
            var playerRows = orderedPlayers(scan.playerRows());
            var staffRows = finishStaff(scan.staffRows(), gameDate);
            contractOwners.addAll(playerRows);
            contractOwners.addAll(staffRows);
            if (staffRows.size() != scan.staffRows().size()) {
                var retained = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Map<String, Object>, Boolean>());
                retained.addAll(staffRows);
                for (var row : scan.staffRows()) if (!retained.contains(row)) contractOwners.add(row);
            }
            var warnings = new ArrayList<>(captureOptionalData(coordinator, gamePluginBase, contractOwners,
                    stream, playerRows.size(), staffRows.size()));
            if (staffNative != null && staffNative.warning() != null) warnings.add(staffNative.warning());
            PlayerFitnessExporter.capture(coordinator, gamePluginBase, scan.playerRows(), gameDate, readers, processors);
            verifyPeopleTable(coordinator, build, gamePluginBase, bounds, pointerTable);
            PlayerExporter.applyGameDate(playerRows, gameDate);
            String gameDateValue = gameDate == null ? "" : gameDate.toString();
            long elapsedMillis = elapsedMillis(started);
            Diagnostics diagnostics = scan.diagnostics();
            log.info(
                    "FM27 people RAM extraction: processors={}, workers={}, slots={}, elapsedMs={}, "
                            + "players={}, staff={}, playerSubtype={}, playerStaffSubtype={}, staffSubtype={}, "
                            + "humanManagerSubtype={}, unknownSubtype={}, invalidBlocks={}, malformedPointers={}, "
                            + "unreadable={}, slowestWorkerMs={}",
                    processors,
                    workers,
                    slotCount,
                    elapsedMillis,
                    playerRows.size(),
                    staffRows.size(),
                    diagnostics.players(),
                    diagnostics.playerStaff(),
                    diagnostics.staff(),
                    diagnostics.humanManagers(),
                    diagnostics.unknown(),
                    diagnostics.invalidBlocks(),
                    diagnostics.malformedPointers(),
                    diagnostics.unreadable(),
                    scan.slowestWorkerMillis());
            return new ExportResult(
                    new PlayerExporter.ExportResult(gameDateValue, playerRows),
                    new StaffExporter.ExportResult(gameDateValue, staffRows),
                    diagnostics,
                    processors,
                    workers,
                    slotCount,
                    elapsedMillis,
                    scan.slowestWorkerMillis(), warnings);
        }
    }

    /** Extra native data may be absent; the identity of its core owners must remain stable. */
    static List<String> captureOptionalData(ProcessMemoryReader reader, Long base, List<Map<String, Object>> rows) throws IOException {
        return captureOptionalData(reader, base, rows, null, 0, 0);
    }

    private static List<String> captureOptionalData(ProcessMemoryReader reader, Long base, List<Map<String, Object>> rows,
            ContractStream stream, int players, int staff) throws IOException {
        var warnings = new ArrayList<String>();
        var guards = reader.platform().supportsGameMemory()
                ? new PersonIdentityGuards(reader, rows, "Optional capture owner") : null;
        boolean contracts = optionalCapture("Detailed contracts and future transfers", rows,
                List.of("_contracts", "_future_contracts", "_award_names", "_contract_competition_names",
                        "transfer_agreed", "future_transfer_club", "future_transfer_date", "future_transfer_contract_end_date"),
                () -> {
                    if (stream == null) ContractExporter.capture(reader, base, rows);
                    else ContractExporter.capture(reader, base, rows, stream, players, staff);
                }, warnings);
        if (!contracts) for (var row : rows) row.put("_future_transfer_profile", "UNAVAILABLE");
        if (contracts) {
            optionalCapture("Award names", rows, List.of("_award_names"),
                    () -> AwardNameExporter.capture(reader, base, rows), warnings);
            optionalCapture("Contract competition names", rows, List.of("_contract_competition_names"),
                    () -> ContractCompetitionNameExporter.capture(reader, base, rows), warnings);
        }
        optionalCapture("Management and staff profiles", rows, List.of("non_playing_profile_hex", "non_playing_profile_sha256"),
                () -> NonPlayingProfileExporter.capture(reader, base, rows), warnings);
        if (guards != null) guards.verify(reader, "Optional capture owner identity changed during extraction");
        return List.copyOf(warnings);
    }

    private static boolean optionalCapture(String feature, List<Map<String, Object>> rows, List<String> fields,
                                           OptionalCapture capture, List<String> warnings) throws IOException {
        try {
            capture.run();
            return true;
        } catch (PlayerSnapshotValidator.PersonIdentityChangedException changed) {
            throw changed;
        } catch (IOException | RuntimeException unavailable) {
            if (Thread.currentThread().isInterrupted() || unavailable instanceof CancellationException) throw unavailable;
            for (var row : rows) for (var field : fields) row.put(field, null);
            warnings.add(feature + " unavailable; affected fields are unknown.");
            log.warn("FM27 {} capture failed ({}); affected fields are unknown and loading will continue", feature,
                    unavailable.getClass().getSimpleName());
            return false;
        }
    }

    @FunctionalInterface private interface OptionalCapture { void run() throws IOException; }

    static void verifyPeopleTable(ProcessMemoryReader reader, int build, Long base, FmOffsets.Bounds bounds, byte[] pointers) throws IOException {
        if (!bounds.equals(FmOffsets.peopleBounds(reader, build, base)))
            throw new PlayerSnapshotValidator.PersonIdentityChangedException("People registry bounds changed during extraction");
        byte[] current = new byte[Math.min(65_536, pointers.length)];
        for (int offset = 0; offset < pointers.length; offset += current.length) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("People registry verification interrupted");
            int count = Math.min(current.length, pointers.length - offset);
            reader.readInto(bounds.start() + offset, current, 0, count);
            if (Arrays.mismatch(pointers, offset, offset + count, current, 0, count) >= 0)
                throw new PlayerSnapshotValidator.PersonIdentityChangedException("People registry slots changed during extraction");
        }
        if (!bounds.equals(FmOffsets.peopleBounds(reader, build, base)))
            throw new PlayerSnapshotValidator.PersonIdentityChangedException("People registry bounds changed during verification");
    }

    ScanResult scanPointerTable(int pid, byte[] pointerTable, ExportMode mode, int workers) throws IOException {
        return scanPointerTable(pid, pointerTable, mode, workers, null);
    }

    ScanResult scanPointerTable(
            int pid,
            byte[] pointerTable,
            ExportMode mode,
            int workers,
            LocalDate gameDate) throws IOException {
        return scanPointerTable(pid, pointerTable, mode, workers, gameDate, null);
    }

    private record StaffNativeLayout(Long moduleBase, ContractRecordLayout contracts, String warning) {
        private StaffNativeLayout(Long moduleBase, ContractRecordLayout contracts) { this(moduleBase, contracts, null); }
    }

    private static StaffNativeLayout staffNativeLayout(ProcessMemoryReader reader, Long suppliedBase) throws IOException {
        if (!reader.platform().supportsGameMemory()) return new StaffNativeLayout(null, ContractRecordLayout.current());
        long base = suppliedBase == null ? FmOffsets.findGamePluginBase(reader) : suppliedBase;
        try {
            String override = System.getProperty(ContractExporter.MODULE_PROPERTY);
            Path module = override == null || override.isBlank() ? reader.maps().stream()
                    .filter(region -> region.contains(base, 1) && !region.path().isBlank())
                    .map(region -> Path.of(region.path())).findFirst().orElse(null) : Path.of(override);
            ContractRecordLayout contracts = module == null ? null
                    : NativeModuleProfile.identify(module).map(ContractRecordLayout::forModule).orElse(null);
            return new StaffNativeLayout(base, contracts);
        } catch (IOException | RuntimeException unavailable) {
            if (Thread.currentThread().isInterrupted() || unavailable instanceof CancellationException) throw unavailable;
            log.warn("FM27 staff contract context unavailable ({}); contract dates will be unknown", unavailable.getClass().getSimpleName());
            return new StaffNativeLayout(base, null, "Staff contract context unavailable; some staff contract fields are unknown.");
        }
    }

    private ScanResult scanPointerTable(int pid, byte[] pointerTable, ExportMode mode, int workers,
                                       LocalDate gameDate, StaffNativeLayout staffNative) throws IOException {
        if (pointerTable.length % Long.BYTES != 0) {
            throw new IOException("People pointer table size is not aligned to 64-bit slots");
        }
        int slotCount = pointerTable.length / Long.BYTES;
        int actualWorkers = Math.min(Math.max(1, workers), Math.max(1, slotCount));
        AtomicInteger nextIndex = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(
                actualWorkers, Thread.ofPlatform().name("fm-people-reader-", 0).factory());
        List<Future<WorkerResult>> futures = new ArrayList<>(actualWorkers);
        java.time.Duration timeout = CaptureBudget.scaledTimeout(java.time.Duration.ofSeconds(SCAN_TIMEOUT_SECONDS), slotCount);
        long deadline = System.nanoTime() + timeout.toNanos();
        try {
            for (int worker = 0; worker < actualWorkers; worker++) {
                futures.add(executor.submit(() -> scanWorker(pid, pointerTable, mode, nextIndex, gameDate, staffNative)));
            }
            List<WorkerResult> results = new ArrayList<>(actualWorkers);
            for (Future<WorkerResult> future : futures) {
                results.add(await(future, deadline, timeout));
            }
            return merge(results);
        } catch (IOException | RuntimeException exception) {
            futures.forEach(future -> future.cancel(true));
            throw exception;
        } finally {
            executor.shutdownNow();
            awaitTermination(executor);
        }
    }

    private WorkerResult scanWorker(
            int pid,
            byte[] pointerTable,
            ExportMode mode,
            AtomicInteger nextIndex,
            LocalDate gameDate,
            StaffNativeLayout staffNative) throws Exception {
        long started = System.nanoTime();
        List<Map<String, Object>> players = new ArrayList<>();
        List<Map<String, Object>> staff = new ArrayList<>();
        MutableDiagnostics diagnostics = new MutableDiagnostics();
        try (ProcessMemoryReader reader = readers.open(pid)) {
            PersonMemoryClassifier classifier = new PersonMemoryClassifier(reader, subtypeLayout);
            Long staffModuleBase = staffNative != null ? staffNative.moduleBase()
                    : mode.includesStaff() && reader.platform().supportsGameMemory()
                        ? FmOffsets.findGamePluginBase(reader) : null;
            StaffExporter staffDecoder = new StaffExporter(staffRecordLayout, staffModuleBase,
                    staffNative == null ? ContractRecordLayout.current() : staffNative.contracts());
            PlayerExporter playerDecoder = new PlayerExporter(recordLayout);
            processChunks(pointerTable.length / Long.BYTES, nextIndex, index -> {
                long person = pointerAt(pointerTable, index);
                if (person == 0) {
                    return;
                }
                if (person < 0 || person > ProcessMemoryReader.MAX_USER_ADDRESS) {
                    diagnostics.malformedPointers++;
                    return;
                }
                try {
                    PersonMemoryClassifier.Classification classification = classifier.classify(person);
                    diagnostics.classified(classification.type());
                    if (mode.includesPlayers() && classification.type().hasPlayerData()) {
                        byte[] identity = readPersonIdentity(reader, classifier, classification, index, person);
                        var row = playerDecoder.decodeClassifiedRow(
                                reader, index, person, classification.type(), gameDate);
                        verifyPersonIdentity(reader, index, person, identity, row.orElse(null));
                        if (row.isPresent()) {
                            players.add(row.get());
                        } else {
                            diagnostics.invalidBlocks++;
                        }
                    }
                    if (mode.includesStaff() && classification.type().hasStandaloneStaffData()) {
                        byte[] identity = readPersonIdentity(reader, classifier, classification, index, person);
                        Map<String, Object> row = staffDecoder.decodeRow(
                                reader, index, person, classification.dynamicOffset());
                        verifyPersonIdentity(reader, index, person, identity, row);
                        if (classification.type() == PersonMemoryClassifier.PersonType.HUMAN_MANAGER
                                && HumanManagerProfiles.isAccountProfile(reader, person,
                                String.valueOf(row.get("name")), staffRecordLayout)) {
                            return;
                        }
                        if (validStaffRow(row)) {
                            staff.add(row);
                        } else {
                            diagnostics.invalidBlocks++;
                        }
                    }
                } catch (PlayerSnapshotValidator.PersonIdentityChangedException changed) {
                    throw changed;
                } catch (IOException | RuntimeException ignored) {
                    diagnostics.unreadable++;
                }
            });
        }
        return new WorkerResult(players, staff, diagnostics.freeze(), elapsedMillis(started));
    }

    private byte[] readPersonIdentity(
            ProcessMemoryReader reader, PersonMemoryClassifier classifier,
            PersonMemoryClassifier.Classification classification, int index, long person) throws IOException {
        byte[] prefix = reader.readBytes(person, identityLayout.prefixBytes());
        PlayerSnapshotValidator.validatePersonIdentity(index, prefix, identityLayout);
        if (!classification.equals(classifier.classify(person))) {
            throw new PlayerSnapshotValidator.PersonIdentityChangedException("PERSON identity type changed");
        }
        return prefix;
    }

    private void verifyPersonIdentity(
            ProcessMemoryReader reader, int index, long person, byte[] before, Map<String, Object> row)
            throws IOException {
        long uid = PlayerSnapshotValidator.validatePersonIdentity(index, before, identityLayout);
        byte[] after = reader.readBytes(person, identityLayout.prefixBytes());
        PlayerSnapshotValidator.validatePersonIdentity(index, after, identityLayout);
        if (!Arrays.equals(before, after)
                || row != null && (!(row.get("unique_id") instanceof Number value) || value.longValue() != uid)) {
            throw new PlayerSnapshotValidator.PersonIdentityChangedException("PERSON identity changed during decoding");
        }
    }

    static void processChunks(int slotCount, AtomicInteger nextIndex, IndexProcessor processor) throws Exception {
        while (true) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("People RAM extraction worker interrupted");
            }
            int start = nextIndex.getAndAdd(CHUNK_SIZE);
            if (start >= slotCount) {
                return;
            }
            int end = Math.min(slotCount, start + CHUNK_SIZE);
            for (int index = start; index < end; index++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("People RAM extraction worker interrupted");
                }
                processor.process(index);
            }
        }
    }

    static int selectedWorkerCount(int availableProcessors, long slotCount) {
        if (slotCount < SMALL_TABLE_SLOT_LIMIT) {
            return 1;
        }
        return Math.max(1, Math.min(MAX_WORKERS, availableProcessors - 2));
    }

    private static ScanResult merge(List<WorkerResult> workers) {
        List<Map<String, Object>> players = new ArrayList<>();
        List<Map<String, Object>> staff = new ArrayList<>();
        Diagnostics diagnostics = Diagnostics.EMPTY;
        long slowestWorkerMillis = 0;
        for (WorkerResult worker : workers) {
            players.addAll(worker.playerRows());
            staff.addAll(worker.staffRows());
            diagnostics = diagnostics.plus(worker.diagnostics());
            slowestWorkerMillis = Math.max(slowestWorkerMillis, worker.elapsedMillis());
        }
        return new ScanResult(players, staff, diagnostics, slowestWorkerMillis);
    }

    static List<Map<String, Object>> finishPlayers(
            List<Map<String, Object>> rawRows,
            LocalDate gameDate) {
        var rows = orderedPlayers(rawRows);
        PlayerExporter.applyGameDate(rows, gameDate);
        return rows;
    }

    private static List<Map<String, Object>> orderedPlayers(List<Map<String, Object>> rawRows) {
        // A comparison sort used to lowercase both names on every comparison.
        record NamedPlayer(String key, int index, Map<String, Object> row) { }
        var players = new ArrayList<NamedPlayer>(rawRows.size());
        for (var row : rawRows) {
            players.add(new NamedPlayer(String.valueOf(row.get("name")).toLowerCase(),
                    ((Number) row.get("index")).intValue(), row));
        }
        players.sort(Comparator.comparing(NamedPlayer::key).thenComparingInt(NamedPlayer::index));
        List<Map<String, Object>> rows = new ArrayList<>(players.size());
        for (var player : players) rows.add(player.row());
        return rows;
    }

    static List<Map<String, Object>> finishStaff(
            List<Map<String, Object>> rawRows,
            LocalDate gameDate) {
        Map<Long, Map<String, Object>> byUniqueId = new HashMap<>();
        for (Map<String, Object> row : rawRows) {
            long uniqueId = ((Number) row.get("unique_id")).longValue();
            byUniqueId.merge(uniqueId, row, PeopleExporter::lowerStaffIndex);
        }
        List<Map<String, Object>> rows = new ArrayList<>(byUniqueId.values());
        rows.sort(Comparator.comparingInt(row -> ((Number) row.get("staff_index")).intValue()));
        StaffExporter.applyAges(rows, gameDate);
        rows.sort(STAFF_NAME_ORDER);
        return rows;
    }

    private static Map<String, Object> lowerStaffIndex(
            Map<String, Object> left,
            Map<String, Object> right) {
        int leftIndex = ((Number) left.get("staff_index")).intValue();
        int rightIndex = ((Number) right.get("staff_index")).intValue();
        return leftIndex <= rightIndex ? left : right;
    }

    private static boolean validStaffRow(Map<String, Object> row) {
        long uniqueId = ((Number) row.get("unique_id")).longValue();
        int ca = ((Number) row.get("ca")).intValue();
        int pa = ((Number) row.get("pa")).intValue();
        String name = String.valueOf(row.get("name"));
        return uniqueId > 0 && !name.isBlank()
                && StaffExporter.validAbility(ca) && StaffExporter.validAbility(pa);
    }

    private static long pointerAt(byte[] pointerTable, int index) {
        int offset = index * Long.BYTES;
        return (pointerTable[offset] & 0xffL)
                | (pointerTable[offset + 1] & 0xffL) << 8
                | (pointerTable[offset + 2] & 0xffL) << 16
                | (pointerTable[offset + 3] & 0xffL) << 24
                | (pointerTable[offset + 4] & 0xffL) << 32
                | (pointerTable[offset + 5] & 0xffL) << 40
                | (pointerTable[offset + 6] & 0xffL) << 48
                | (pointerTable[offset + 7] & 0xffL) << 56;
    }

    private static WorkerResult await(Future<WorkerResult> future, long deadline, java.time.Duration timeout) throws IOException {
        try {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                throw new TimeoutException("People extraction deadline exceeded");
            }
            return future.get(remaining, TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading FM27 people data", exception);
        } catch (CancellationException exception) {
            throw new IOException("FM27 people extraction was cancelled", exception);
        } catch (TimeoutException exception) {
            throw new IOException("FM27 people extraction exceeded " + timeout.toSeconds() + " seconds", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof InterruptedException interrupted) {
                throw new IOException("FM27 people extraction worker was interrupted", interrupted);
            }
            if (cause instanceof IOException ioException) {
                throw ioException;
            }
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IOException("Could not read FM27 people data", cause);
        }
    }

    private static void awaitTermination(ExecutorService executor) {
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("FM27 people extraction workers did not terminate within 5 seconds");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static long elapsedMillis(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    enum ExportMode {
        PLAYERS,
        STAFF,
        COMBINED;

        boolean includesPlayers() {
            return this != STAFF;
        }

        boolean includesStaff() {
            return this != PLAYERS;
        }
    }

    @FunctionalInterface
    interface ReaderFactory {
        ProcessMemoryReader open(int pid) throws IOException;
    }

    @FunctionalInterface
    interface IndexProcessor {
        void process(int index) throws Exception;
    }

    public record ExportResult(
            PlayerExporter.ExportResult players,
            StaffExporter.ExportResult staff,
            Diagnostics diagnostics,
            int detectedProcessors,
            int selectedWorkers,
            int slotCount,
            long elapsedMillis,
            long slowestWorkerMillis,
            List<String> warnings) {
        public ExportResult { warnings = warnings == null ? List.of() : List.copyOf(warnings); }
        public ExportResult(PlayerExporter.ExportResult players, StaffExporter.ExportResult staff, Diagnostics diagnostics,
                            int detectedProcessors, int selectedWorkers, int slotCount, long elapsedMillis, long slowestWorkerMillis) {
            this(players, staff, diagnostics, detectedProcessors, selectedWorkers, slotCount, elapsedMillis, slowestWorkerMillis, List.of());
        }
    }

    record ScanResult(
            List<Map<String, Object>> playerRows,
            List<Map<String, Object>> staffRows,
            Diagnostics diagnostics,
            long slowestWorkerMillis) {
    }

    private record WorkerResult(
            List<Map<String, Object>> playerRows,
            List<Map<String, Object>> staffRows,
            Diagnostics diagnostics,
            long elapsedMillis) {
    }

    public record Diagnostics(
            long players,
            long playerStaff,
            long staff,
            long humanManagers,
            long unknown,
            long invalidBlocks,
            long malformedPointers,
            long unreadable) {
        private static final Diagnostics EMPTY = new Diagnostics(0, 0, 0, 0, 0, 0, 0, 0);

        private Diagnostics plus(Diagnostics other) {
            return new Diagnostics(
                    players + other.players,
                    playerStaff + other.playerStaff,
                    staff + other.staff,
                    humanManagers + other.humanManagers,
                    unknown + other.unknown,
                    invalidBlocks + other.invalidBlocks,
                    malformedPointers + other.malformedPointers,
                    unreadable + other.unreadable);
        }
    }

    private static final class MutableDiagnostics {
        private long players;
        private long playerStaff;
        private long staff;
        private long humanManagers;
        private long unknown;
        private long invalidBlocks;
        private long malformedPointers;
        private long unreadable;

        private void classified(PersonMemoryClassifier.PersonType type) {
            switch (type) {
                case PLAYER -> players++;
                case PLAYER_STAFF -> playerStaff++;
                case STAFF -> staff++;
                case HUMAN_MANAGER -> humanManagers++;
                case UNKNOWN -> unknown++;
            }
        }

        private Diagnostics freeze() {
            return new Diagnostics(
                    players,
                    playerStaff,
                    staff,
                    humanManagers,
                    unknown,
                    invalidBlocks,
                    malformedPointers,
                    unreadable);
        }
    }
}
