package com.github.fmaiassistent.exporter;

import com.github.fmaiassistent.domain.ContractSnapshot;
import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.managedclub.ManagedClubMemoryReader;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import com.github.fmaiassistent.memory.ProcessReaders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HexFormat;
import java.io.IOException;
import com.github.fmaiassistent.memory.ProcessMemoryReader;
import com.github.fmaiassistent.memory.MemoryRegion;
import com.github.fmaiassistent.memory.ContractRecordLayout;
import com.github.fmaiassistent.domain.FutureTransferSnapshot;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Passive RAM check for the loaded save used to verify Steam build 26797085. */
@EnabledIfSystemProperty(named = "fm27.live.steam26797085", matches = "true")
class Steam26797085LiveTest {
    @Test
    void validatesCurrentSaveAndNativeFeatures() throws Exception {
        int pid = Integer.getInteger("fm27.live.pid", -1);
        assertThat(pid).isPositive();
        String profile = NativeModuleProfile.STEAM_26797085_SHA256;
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
        var contracts = people.players().rows().stream()
                .flatMap(row -> ((List<?>) row.get("_contracts")).stream())
                .map(ContractSnapshot.class::cast).toList();
        assertThat(contracts).isNotEmpty();
        assertThat(contracts).noneMatch(contract -> contract.kind().startsWith("UNSUPPORTED_"));
        var owners = new java.util.ArrayList<Map<String, Object>>(people.players().rows());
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
        Files.writeString(Path.of("target/steam-26797085-verification.json"),
                JsonMapper.builder().build().writeValueAsString(Map.of(
                        "steamBuild", 26797085L, "profile", profile,
                        "players", people.players().rows().size(), "staff", people.staff().rows().size(),
                        "clubs", clubs.rows().size(), "competitions", competitions.rows().size(),
                        "fixtures", fixtures.rows().size(), "diagnostics", people.diagnostics(),
                        "managedClub", manager.clubName(), "gameDate", people.players().gameDate())));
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
        Files.writeString(Path.of("target/contracts-26797085-captured.json"), mapper.writeValueAsString(fixtures));
    }
}
