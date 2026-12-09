package com.github.fmaiassistent.memory;

import com.github.fmaiassistent.linux.FmOffsets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Steam27154886LayoutsTest {
    private static final String PROFILE = NativeModuleProfile.STEAM_27154886_SHA256;

    @Test
    void mapsTheIndependentlyCapturedImageAndNativeRoots() throws Exception {
        try (var input = getClass().getResourceAsStream("/fm27/steam-27154886-identity.json")) {
            assertThat(input).isNotNull();
            byte[] bytes = input.readNBytes(16_385);
            assertThat(bytes.length).isLessThanOrEqualTo(16_384);
            var identity = JsonMapper.builder().build().readTree(bytes);
            assertThat(identity.path("moduleSha256").asString()).isEqualTo(PROFILE);
            assertThat(identity.path("moduleBytes").asLong()).isEqualTo(401_909_208L);
            assertThat(identity.path("steamBuild").asLong()).isEqualTo(27154886L);
            assertThat(NativeModuleProfile.supported(PROFILE)).isTrue();
            assertThat(NativeModuleProfile.supportedProfiles()).contains(PROFILE);
            assertThat(identity.path("roots").size()).isEqualTo(65);
            for (var root : identity.path("roots")) {
                int legacy = Integer.decode(root.path("legacy").asString());
                int expected = Integer.decode(root.path("rva").asString());
                assertThat(NativeModuleProfile.mapsRva(PROFILE, legacy)).isTrue();
                assertThat(NativeModuleProfile.rva(PROFILE, legacy)).isEqualTo(expected);
            }
        }
        assertThat(FmOffsets.knownTableRva(PROFILE, FmOffsets.DEFAULT_BUILD)).isEqualTo(0x58D84E0L);
        assertThat(FmOffsets.currentDateRva(PROFILE, FmOffsets.DEFAULT_BUILD)).isEqualTo(0x5883560L);
        assertThat(FmOffsets.currentHumanManagerRva(PROFILE, FmOffsets.DEFAULT_BUILD)).hasValue(0x58C9E40L);
        assertThat(FutureTransferLayout.forModule(PROFILE).managerRoot()).isEqualTo(0x58C9B00);
        assertThat(ClubUefaCoefficientLayout.forModule(PROFILE).ruleVersionRva()).isEqualTo(0x589882AL);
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
