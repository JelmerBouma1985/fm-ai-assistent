package com.github.fmaiassistent.exporter;

import com.github.fmaiassistent.domain.ContractSnapshot;
import com.github.fmaiassistent.domain.FutureTransferSnapshot;
import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.managedclub.ManagedClubMemoryReader;
import com.github.fmaiassistent.memory.ContractRecordLayout;
import com.github.fmaiassistent.memory.MemoryRegion;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import com.github.fmaiassistent.memory.ProcessMemoryReader;
import com.github.fmaiassistent.memory.ProcessReaders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Passive RAM check for the loaded save used to verify Steam build 27154886. */
@EnabledIfSystemProperty(named = "fm27.live.steam27154886", matches = "true")
class Steam27154886LiveTest {
    @Test
    void validatesCurrentSaveAndNativeFeatures() throws Exception {
        int pid = Integer.getInteger("fm27.live.pid", -1);
        assertThat(pid).isPositive();
        String profile = NativeModuleProfile.STEAM_27154886_SHA256;
        try (var reader = ProcessReaders.open(pid)) {
            long base = FmOffsets.findGamePluginBase(reader);
            assertThat(FmOffsets.moduleProfile(reader, base)).isEqualTo(profile);
            assertThat(FmOffsets.peopleBounds(reader, FmOffsets.DEFAULT_BUILD, base).count()).isPositive();
        }
        var manager = new ManagedClubMemoryReader().read(pid, FmOffsets.DEFAULT_BUILD, null);
        assertThat(manager.managerUniqueId()).isPositive();
        assertThat(manager.clubName()).isNotBlank();
        var people = new PeopleExporter().exportAllPeople(pid, FmOffsets.DEFAULT_BUILD, null);
        assertThat(people.players().gameDate()).isNotBlank();
        assertThat(people.players().rows()).isNotEmpty();
        assertThat(people.staff().rows()).isNotEmpty();
        PlayerSnapshotValidator.validate(people.players().rows(), people.slotCount(), people.players().gameDate());
        PlayerSnapshotValidator.validateStaff(people.staff().rows(), people.staff().gameDate(), people.players().rows().size());
        assertThat(people.diagnostics().invalidBlocks()).isZero();
        assertThat(people.diagnostics().malformedPointers()).isZero();
        assertThat(people.diagnostics().unreadable()).isZero();
        assertThat(people.players().rows()).allSatisfy(row ->
                assertThat(row.get("_contract_profile")).isEqualTo(profile));
        var fitnessCounts = new LinkedHashMap<String, Long>();
        for (String field : List.of("condition", "sharpness", "fatigue", "match_load", "training_load",
                "injury_susceptibility", "overall_risk")) {
            long known = people.players().rows().stream().filter(row -> row.get(field) != null).count();
            fitnessCounts.put(field, known);
            assertThat(known).as(field + " available players").isPositive();
        }
        captureFitness(pid, profile, people.players().gameDate(), people.players().rows());
        var contracts = people.players().rows().stream()
                .flatMap(row -> ((List<?>) row.get("_contracts")).stream())
                .map(ContractSnapshot.class::cast).toList();
        assertThat(contracts).isNotEmpty();
        assertThat(contracts).extracting(ContractSnapshot::kind).contains("FULL", "BASIC", "LOAN", "B_CLUB");
        var unsupportedContracts = contracts.stream()
                .filter(contract -> contract.kind().startsWith("UNSUPPORTED_")).toList();
        // This save also contains YOUTH_TRIAL_CONTRACT, which has no decoder in any supported image.
        assertThat(unsupportedContracts).allSatisfy(contract ->
                assertThat(contract.kind()).isEqualTo("UNSUPPORTED_4f6fd88"));
        System.out.println("Undecoded YOUTH_TRIAL_CONTRACT records: " + unsupportedContracts.size());
        var owners = new ArrayList<>(people.players().rows());
        owners.addAll(people.staff().rows());
        captureContracts(pid, profile, owners);
        var clubs = new ClubExporter().exportAllClubs(pid, FmOffsets.DEFAULT_BUILD, null);
        PlayerSnapshotValidator.validateClubs(clubs.rows(), people.players().rows().size());
        assertThat(clubs.identityProfile()).isEqualTo(profile);
        assertThat(clubs.rows()).isNotEmpty();
        assertThat(clubs.nativeRecords()).anyMatch(club -> club.uefaCoefficientHex() != null);
        assertThat(clubs.nativeRecords()).anyMatch(club -> club.financialLedgerHex() != null);
        var competitions = CompetitionExporter.withClubReferences(
                new CompetitionExporter().exportAllCompetitions(pid, FmOffsets.DEFAULT_BUILD, null), clubs);
        PlayerSnapshotValidator.validateCompetitions(competitions.rows(), people.players().rows().size());
        assertThat(competitions.rows()).isNotEmpty();
        var fixtures = new FixtureExporter(new ManagedClubMemoryReader())
                .exportManagedClubFixtures(pid, FmOffsets.DEFAULT_BUILD, null);
        assertThat(fixtures.rows()).isNotEmpty();
        var report = new LinkedHashMap<String, Object>(Map.of(
                        "steamBuild", 27154886L, "profile", profile,
                        "players", people.players().rows().size(), "staff", people.staff().rows().size(),
                        "clubs", clubs.rows().size(), "competitions", competitions.rows().size(),
                        "fixtures", fixtures.rows().size(), "diagnostics", people.diagnostics(),
                        "managedClub", manager.clubName(), "gameDate", people.players().gameDate()));
        report.put("fitnessKnown", fitnessCounts);
        report.put("unsupportedYouthTrialContracts", unsupportedContracts.size());
        Files.writeString(Path.of("target/steam-27154886-verification.json"),
                JsonMapper.builder().build().writeValueAsString(report));
    }

    private static void captureFitness(int pid, String profile, String date,
            List<Map<String, Object>> players) throws Exception {
        var memory = new LinkedHashMap<String, String>();
        var inputs = new ArrayList<Map<String, Object>>();
        try (var source = ProcessReaders.open(pid)) {
            long base = FmOffsets.findGamePluginBase(source);
            // Cover both native PLAYER and PLAYER_AND_NON_PLAYER complete-object displacements.
            for (int displacement : new int[]{0x288, 0x380}) {
                for (var player : players) {
                    // Capture a populated training graph as well as both native object shapes.
                    if (displacement == 0x288 && player.get("training_load") == null) continue;
                    long person = Long.decode(player.get("record").toString());
                    long locator = source.readU64(source.readU64(person) - 8);
                    if (source.readI32(locator + 4) != displacement) continue;
                    var row = new LinkedHashMap<String, Object>();
                    for (String key : List.of("record", "condition", "sharpness", "fatigue")) row.put(key, player.get(key));
                    inputs.add(row);
                    break;
                }
            }
            assertThat(inputs).hasSize(2);
            var recorder = new ProcessMemoryReader() {
                private int total;
                public int pid() { return pid; }
                public Platform platform() { return source.platform(); }
                public List<MemoryRegion> maps() throws IOException { return source.maps(); }
                public void close() { }
                public byte[] readBytes(long address, int size) throws IOException {
                    if (size < 0 || size > 262144 - total) throw new IOException("Fitness fixture exceeds cap");
                    byte[] raw = source.readBytes(address, size);
                    total += size;
                    String hex = HexFormat.of().formatHex(raw);
                    String previous = memory.putIfAbsent(address + ":" + size, hex);
                    if (previous != null && !previous.equals(hex)) throw new IOException("Fitness fixture changed");
                    return raw;
                }
            };
            var expected = inputs.stream().map(row -> (Map<String, Object>) new LinkedHashMap<>(row)).toList();
            var method = PlayerFitnessExporter.class.getDeclaredMethod("captureRows", ProcessMemoryReader.class,
                    long.class, List.class, java.time.LocalDate.class, String.class);
            method.setAccessible(true);
            String property = PlayerMedicalAssessmentReader.ARCHIVE_PROPERTY;
            String previous = System.getProperty(property);
            try {
                // Keep the fixture self-contained; archive fallback is verified by its own captured tests.
                System.setProperty(property, Path.of("target/missing-27154886-injury-history.cmt").toAbsolutePath().toString());
                method.invoke(null, recorder, base, expected, java.time.LocalDate.parse(date), profile);
            } finally {
                if (previous == null) System.clearProperty(property); else System.setProperty(property, previous);
            }
            assertThat(expected.getFirst().get("training_load")).isNotNull();
            Files.writeString(Path.of("target/player-fitness-calculated-27154886-captured.json"),
                    JsonMapper.builder().build().writeValueAsString(Map.of("moduleSha256", profile, "module", base,
                            "date", date, "input", inputs, "expected", expected, "memory", memory)));
        }
    }
    private static void captureContracts(int pid, String profile, List<Map<String, Object>> owners) throws Exception {
        var mapper = JsonMapper.builder().build();
        var fixtures = new ArrayList<Map<String, Object>>();
        try (var source = ProcessReaders.open(pid)) {
            long base = FmOffsets.findGamePluginBase(source);
            for (String kind : List.of("FULL", "BASIC", "LOAN", "B_CLUB", "FUTURE")) {
                var owner = owners.stream().filter(row -> kind.equals("FUTURE")
                        ? !((List<?>) row.get("_future_contracts")).isEmpty()
                        : ((List<?>) row.get("_contracts")).stream()
                                .map(ContractSnapshot.class::cast).anyMatch(c -> c.kind().equals(kind)))
                        .findFirst().orElseThrow();
                Object address = owner.containsKey("record") ? owner.get("record") : owner.get("record_address");
                long person = address instanceof Number n ? n.longValue() : Long.decode(address.toString());
                long uid = ((Number) owner.get("unique_id")).longValue();
                var memory = new LinkedHashMap<String, String>();
                var recorder = new ProcessMemoryReader() {
                    private int total;
                    public int pid() { return pid; }
                    public Platform platform() { return source.platform(); }
                    public List<MemoryRegion> maps() throws IOException { return source.maps(); }
                    public void close() { }
                    public byte[] readBytes(long at, int size) throws IOException {
                        if (size < 0 || size > 262144 - total) throw new IOException("Fixture capture exceeds cap");
                        total += size;
                        byte[] bytes = source.readBytes(at, size);
                        String previous = memory.putIfAbsent(at + ":" + size, HexFormat.of().formatHex(bytes));
                        if (previous != null && !previous.equals(HexFormat.of().formatHex(bytes)))
                            throw new IOException("Fixture changed during capture");
                        return bytes;
                    }
                };
                var fixture = new LinkedHashMap<String, Object>();
                fixture.put("kind", kind); fixture.put("person", person); fixture.put("uid", uid);
                fixture.put("base", base); fixture.put("memory", memory);
                var exporter = new ContractExporter(recorder, base, ContractRecordLayout.forModule(profile));
                if (kind.equals("FUTURE")) {
                    var transfer = (FutureTransferSnapshot) ((List<?>) owner.get("_future_contracts")).getFirst();
                    int offer = transfer.employment().offerIndex();
                    fixture.put("offer", offer);
                    fixture.put("future", exporter.readFutureEmployment(person, uid, offer).orElseThrow());
                } else fixture.put("contracts", exporter.read(person, uid));
                fixtures.add(fixture);
            }
        }
        Files.writeString(Path.of("target/contracts-27154886-captured.json"), mapper.writeValueAsString(fixtures));
    }
}
