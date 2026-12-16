package com.github.fmaiassistent.memory;

import com.github.fmaiassistent.linux.FmOffsets;
import com.github.fmaiassistent.exporter.PlayerSnapshotValidator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Steam27154886LayoutsTest {
    private static final String PROFILE = NativeModuleProfile.STEAM_27154886_SHA256;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(longs = {27154886L, 27314995L})
    void scoutingMatchesCapturedNativeCallsAndSelectsTheExactBuild(long build) throws Exception {
        String profile = build == 27314995L ? NativeModuleProfile.STEAM_27314995_SHA256 : PROFILE;
        var current = ScoutingReportLayout.forModule(profile);
        assertThat(current).isEqualTo(build == 27314995L ? ScoutingReportLayout.steam27314995() : ScoutingReportLayout.current());
        var original = ScoutingReportLayout.forModule(NativeModuleProfile.FM27_SHA256);
        assertThat(original).isEqualTo(ScoutingReportLayout.original());
        assertThatThrownBy(() -> ScoutingReportLayout.forModule(NativeModuleProfile.STEAM_26797085_SHA256))
                .isInstanceOf(java.io.IOException.class).hasMessageContaining("not supported");

        try (var input = getClass().getResourceAsStream("/fm27/scouting-" + build + "-anchors.json")) {
            assertThat(input).isNotNull();
            byte[] bytes = input.readNBytes(16_385);
            assertThat(bytes.length).isLessThanOrEqualTo(16_384);
            var fixture = JsonMapper.builder().build().readTree(bytes);
            assertThat(fixture.path("moduleSha256").asString()).isEqualTo(profile);
            assertThat(fixture.path("mapping").size()).isEqualTo(16);
            for (var entry : fixture.path("mapping").properties()) {
                var accessor = ScoutingReportLayout.class.getMethod(entry.getKey());
                assertThat(((Number) accessor.invoke(current)).longValue())
                        .isEqualTo(Long.decode(entry.getValue().path("current").asString()));
                assertThat(((Number) accessor.invoke(original)).longValue())
                        .isEqualTo(Long.decode(entry.getValue().path("old").asString()));
            }
            assertThat(fixture.path("nativeCalls").size()).isEqualTo(17);
            for (var call : fixture.path("nativeCalls")) {
                long owner = ((Number) ScoutingReportLayout.class.getMethod(call.path("owner").asString())
                        .invoke(current)).longValue();
                long target = ((Number) ScoutingReportLayout.class.getMethod(call.path("field").asString())
                        .invoke(current)).longValue();
                long address = Long.decode(call.path("rva").asString());
                byte[] instruction = HexFormat.of().parseHex(call.path("bytes").asString());
                assertThat(address).isEqualTo(owner + Long.decode(call.path("offset").asString()));
                assertThat(instruction[0]).isEqualTo((byte) 0xE8);
                assertThat(instruction.length).isEqualTo(5);
                int displacement = ByteBuffer.wrap(instruction).order(ByteOrder.LITTLE_ENDIAN).getInt(1);
                assertThat(address + instruction.length + displacement).isEqualTo(target);
            }
            for (var reference : fixture.path("poolReferences")) {
                long target = ((Number) ScoutingReportLayout.class.getMethod(reference.path("field").asString())
                        .invoke(current)).longValue();
                byte[] instruction = HexFormat.of().parseHex(reference.path("bytes").asString());
                int displacement = ByteBuffer.wrap(instruction).order(ByteOrder.LITTLE_ENDIAN)
                        .getInt(reference.path("displacementOffset").asInt());
                assertThat(Long.decode(reference.path("rva").asString()) + instruction.length + displacement)
                        .isEqualTo(target);
            }
            if (build == 27314995L) {
                var rtti = fixture.path("recruitmentEntryRtti");
                assertThat(rtti.path("name").asString()).isEqualTo(".?AVSCOUT_ASSIGNMENT_ENTRY@@");
                long destructor = ByteBuffer.wrap(HexFormat.of().parseHex(rtti.path("destructorPointerHex").asString()))
                        .order(ByteOrder.LITTLE_ENDIAN).getLong() - Long.decode(rtti.path("imageBase").asString());
                assertThat(destructor).isEqualTo(current.recruitmentEntryDeleteRva());
                assertThat(fixture.path("poolReferences")).isNotEmpty();
            }
        }
    }

    @Test
    void scoutingRejectsDriftInEveryMemberForBothVerifiedBuilds() throws Exception {
        var components = ScoutingReportLayout.class.getRecordComponents();
        var constructor = ScoutingReportLayout.class.getConstructor(
                Arrays.stream(components).map(java.lang.reflect.RecordComponent::getType).toArray(Class<?>[]::new));
        for (var layout : List.of(ScoutingReportLayout.current(), ScoutingReportLayout.original(),
                ScoutingReportLayout.steam27314995())) {
            PlayerSnapshotValidator.validateScoutingReportLayout(layout);
            for (int changed = 0; changed < components.length; changed++) {
                Object[] values = new Object[components.length];
                for (int index = 0; index < components.length; index++) {
                    Number value = (Number) components[index].getAccessor().invoke(layout);
                    int delta = index == changed ? 1 : 0;
                    if (components[index].getType() == long.class) values[index] = value.longValue() + delta;
                    else values[index] = value.intValue() + delta;
                }
                var shifted = constructor.newInstance(values);
                assertThatThrownBy(() -> PlayerSnapshotValidator.validateScoutingReportLayout(shifted))
                        .isInstanceOf(java.io.IOException.class).hasMessageContaining("anchor failed");
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(longs = {27154886L, 27314995L})
    void mapsTheIndependentlyCapturedImageAndNativeRoots(long build) throws Exception {
        String profile = build == 27314995L ? NativeModuleProfile.STEAM_27314995_SHA256 : PROFILE;
        long delta = build == 27314995L ? 0x1000 : 0;
        try (var input = getClass().getResourceAsStream("/fm27/steam-" + build + "-identity.json")) {
            assertThat(input).isNotNull();
            byte[] bytes = input.readNBytes(16_385);
            assertThat(bytes.length).isLessThanOrEqualTo(16_384);
            var identity = JsonMapper.builder().build().readTree(bytes);
            assertThat(identity.path("moduleSha256").asString()).isEqualTo(profile);
            assertThat(identity.path("moduleBytes").asLong()).isEqualTo(build == 27314995L ? 411_553_240L : 401_909_208L);
            assertThat(identity.path("steamBuild").asLong()).isEqualTo(build);
            assertThat(NativeModuleProfile.supported(profile)).isTrue();
            assertThat(NativeModuleProfile.supportedProfiles()).contains(profile);
            assertThat(identity.path("roots").size()).isEqualTo(65);
            for (var root : identity.path("roots")) {
                int legacy = Integer.decode(root.path("legacy").asString());
                int expected = Integer.decode(root.path("rva").asString());
                assertThat(NativeModuleProfile.mapsRva(profile, legacy)).isTrue();
                assertThat(NativeModuleProfile.rva(profile, legacy)).isEqualTo(expected);
            }
        }
        assertThat(FmOffsets.knownTableRva(profile, FmOffsets.DEFAULT_BUILD)).isEqualTo(0x58D84E0L + delta);
        assertThat(FmOffsets.currentDateRva(profile, FmOffsets.DEFAULT_BUILD)).isEqualTo(0x5883560L + delta);
        assertThat(FmOffsets.currentHumanManagerRva(profile, FmOffsets.DEFAULT_BUILD)).hasValue(0x58C9E40L + delta);
        assertThat(NativeModuleProfile.mapsRva(profile, 0x123456)).isFalse();
        assertThatThrownBy(() -> NativeModuleProfile.rva(profile, 0x123456))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not verified");
        assertThat(FutureTransferLayout.forModule(profile).managerRoot()).isEqualTo(0x58C9B00 + delta);
        assertThat(ClubUefaCoefficientLayout.forModule(profile).ruleVersionRva()).isEqualTo(0x589882AL + delta);
    }

    @Test
    void medicalCutoffUsesTheNewObjectFieldsAndKeepsThePreviousBuildCompatible() {
        assertThat(NativeModuleProfile.supportsFitness(PROFILE)).isTrue();
        var medical = PlayerMedicalAssessmentLayout.forModule(PROFILE);
        assertThat(medical.statusCutoffFlagRva()).isEqualTo(0x58D5FB7L);
        assertThat(medical.statusManagerRva()).isEqualTo(0x58DFDE8L);
        assertThat(medical.statusCutoffDayRel()).isEqualTo(0x154);
        assertThat(medical.statusCutoffYearRel()).isEqualTo(0x156);
        var previous = PlayerMedicalAssessmentLayout.forModule(NativeModuleProfile.STEAM_26797085_SHA256);
        assertThat(previous.statusCutoffDayRel()).isEqualTo(0x164);
        assertThat(previous.statusCutoffYearRel()).isEqualTo(0x166);
        assertThat(PlayerTrainingSelectionLayout.forModule(PROFILE).codeAnchors()).hasSize(4);
    }

    @Test
    void unknownRootsRemainUnavailableAndThePreviousImageKeepsItsOwnRoots() {
        assertThat(NativeModuleProfile.mapsRva(PROFILE, 0x123456)).isFalse();
        assertThatThrownBy(() -> NativeModuleProfile.rva(PROFILE, 0x123456))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not verified");
        assertThat(FmOffsets.knownTableRva(NativeModuleProfile.STEAM_26797085_SHA256, FmOffsets.DEFAULT_BUILD))
                .isEqualTo(0x587B6D0L);
        assertThat(NativeModuleProfile.rva(PROFILE, 0x56AD378) -
                NativeModuleProfile.rva(NativeModuleProfile.STEAM_26797085_SHA256, 0x56AD378))
                .isNotEqualTo(NativeModuleProfile.rva(PROFILE, 0x57035E8) -
                        NativeModuleProfile.rva(NativeModuleProfile.STEAM_26797085_SHA256, 0x57035E8));
    }
}
