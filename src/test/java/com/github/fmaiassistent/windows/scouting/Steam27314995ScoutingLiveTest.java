package com.github.fmaiassistent.windows.scouting;

import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import com.github.fmaiassistent.memory.ProcessMemoryReader;
import com.github.fmaiassistent.memory.ProcessReaders;
import com.github.fmaiassistent.memory.ScoutingReportLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in write check: creates/replaces one explicitly selected player's real FM report. */
@EnabledIfSystemProperty(named = "fm27.live.scouting", matches = "true")
class Steam27314995ScoutingLiveTest {
    @Test
    void createsAndReplacesReportsWithoutDuplicatesOrChangingScoutAttributes() throws Exception {
        int pid = Integer.getInteger("fm27.live.pid", -1);
        long uid = Long.getLong("fm27.live.scouting.uid", -1L);
        assertThat(pid).isPositive();
        assertThat(uid).isPositive();
        var layout = ScoutingReportLayout.forModule(NativeModuleProfile.STEAM_27314995_SHA256);
        var writer = new WindowsScoutingWriter();
        try (var reader = ProcessReaders.open(pid)) {
            long base = FmOffsets.findGamePluginBase(reader);
            assertThat(FmOffsets.moduleProfile(reader, base)).isEqualTo(NativeModuleProfile.STEAM_27314995_SHA256);
            var context = WindowsScoutingWriter.resolve(reader, base, Set.of(uid), layout);
            var target = context.targets().get(uid);
            int judgement = reader.readU16(context.scout().complete() + layout.judgementRel());
            var before = reports(reader, context, target, layout);
            var ordinary = writer.scout(pid, List.of(uid), false, (done, total) -> { });
            assertThat(ordinary.created()).isEqualTo(before.isEmpty() ? 1 : 0);
            assertThat(ordinary.updated()).isEqualTo(before.isEmpty() ? 0 : 1);
            verify(reader, context, target, layout, judgement, false);
            var perfect = writer.scout(pid, List.of(uid), true, (done, total) -> { });
            assertThat(perfect.created()).isZero();
            assertThat(perfect.updated()).isEqualTo(1);
            var proof = verify(reader, context, target, layout, judgement, true);
            Files.writeString(Path.of("target/steam-27314995-scouting-verification.json"),
                    JsonMapper.builder().build().writeValueAsString(Map.of(
                            "steamBuild", 27314995, "playerUid", uid, "scout", context.scout().name(),
                            "originalJudgement", judgement, "ordinary", ordinary, "perfect", perfect,
                            "profileReports", proof, "recruitmentCopies", 1)));
        }
    }

    private static List<Map<String, Object>> verify(ProcessMemoryReader reader,
            WindowsScoutingWriter.Context context, WindowsScoutingWriter.Target target,
            ScoutingReportLayout layout, int judgement, boolean perfect) throws Exception {
        assertThat(reader.readU16(context.scout().complete() + layout.judgementRel())).isEqualTo(judgement);
        var reports = reports(reader, context, target, layout);
        assertThat(reports).hasSize(1);
        assertThat(reports.getFirst()).containsEntry("percent", 100).containsEntry("category", 5);
        if (perfect) assertThat(reports.getFirst()).containsEntry("jca", 20);
        long data = reader.readU64(context.human() + layout.humanDataRel());
        assertThat(data).isPositive();
        long vector = data + layout.recruitmentContextRel() + layout.recruitmentEntriesRel();
        var copies = new ArrayList<Map<String, Object>>();
        for (long entry : pointers(reader, vector)) {
            if (reader.readU64(entry) != FmOffsets.findGamePluginBase(reader) + layout.recruitmentEntryVtableRva()) continue;
            long tag = reader.readU64(entry + layout.recruitmentEntryTagRel());
            if (tag != 0 && reader.readU64(tag + layout.tagPersonRel()) == target.person()) {
                copies.add(report(reader, tag, context, layout));
            }
        }
        assertThat(copies).hasSize(1);
        assertThat(copies.getFirst()).containsEntry("percent", 100)
                .containsEntry("jca", reports.getFirst().get("jca"));
        return reports;
    }

    private static List<Map<String, Object>> reports(ProcessMemoryReader reader,
            WindowsScoutingWriter.Context context, WindowsScoutingWriter.Target target,
            ScoutingReportLayout layout) throws Exception {
        var reports = new ArrayList<Map<String, Object>>();
        for (long tag : pointers(reader, context.human() + layout.reportsRel())) {
            if (reader.readU64(tag + layout.tagPersonRel()) == target.person()) {
                reports.add(report(reader, tag, context, layout));
            }
        }
        return reports;
    }

    private static Map<String, Object> report(ProcessMemoryReader reader, long tag,
            WindowsScoutingWriter.Context context, ScoutingReportLayout layout) throws Exception {
        assertThat(reader.readU64(tag + layout.tagStaffRel())).isEqualTo(context.scout().person());
        assertThat(reader.readU64(tag + layout.tagTeamRel())).isEqualTo(context.team());
        long extra = reader.readU64(tag + layout.extraRel());
        assertThat(extra).isPositive();
        return Map.of("tag", tag, "percent", reader.readU8(tag + layout.percentRel()),
                "category", reader.readU8(tag + layout.categoryRel()), "jca", reader.readU8(extra + layout.extraJcaRel()));
    }

    private static List<Long> pointers(ProcessMemoryReader reader, long vector) throws Exception {
        long begin = reader.readU64(vector), end = reader.readU64(vector + 8), capacity = reader.readU64(vector + 16);
        assertThat(begin).isLessThanOrEqualTo(end);
        assertThat(end).isLessThanOrEqualTo(capacity);
        assertThat(end - begin).isBetween(0L, 4_000_000L);
        assertThat((end - begin) % 8).isZero();
        var pointers = new ArrayList<Long>();
        for (long at = begin; at < end; at += 8) pointers.add(reader.readU64(at));
        return pointers;
    }
}
