package com.github.fmaiassistent.memory;

import com.github.fmaiassistent.linux.FmOffsets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Steam26797085LayoutsTest {
    private static final String PROFILE = NativeModuleProfile.STEAM_26797085_SHA256;

    @Test
    void mapsCapturedNativeRootsIncludingChangedContractTypesAndManagers() throws Exception {
        try (var input = getClass().getResourceAsStream("/fm27/steam-26797085-identity.json")) {
            byte[] bytes = input.readNBytes(16_385);
            assertThat(bytes.length).isLessThanOrEqualTo(16_384);
            var identity = JsonMapper.builder().build().readTree(bytes);
            assertThat(identity.path("moduleSha256").asString()).isEqualTo(PROFILE);
            assertThat(identity.path("steamBuild").asLong()).isEqualTo(26797085L);
            assertThat(NativeModuleProfile.supported(PROFILE)).isTrue();
            assertThat(identity.path("roots").size()).isEqualTo(65);
            for (var root : identity.path("roots")) {
                int legacy = Integer.decode(root.path("legacy").asString());
                int expected = Integer.decode(root.path("rva").asString());
                assertThat(NativeModuleProfile.mapsRva(PROFILE, legacy)).isTrue();
                assertThat(NativeModuleProfile.rva(PROFILE, legacy)).isEqualTo(expected);
            }
        }
        assertThat(FmOffsets.knownTableRva(PROFILE, FmOffsets.DEFAULT_BUILD)).isEqualTo(0x587B6D0L);
        assertThat(FmOffsets.currentDateRva(PROFILE, FmOffsets.DEFAULT_BUILD)).isEqualTo(0x58268E0L);
        assertThat(FmOffsets.currentHumanManagerRva(PROFILE, FmOffsets.DEFAULT_BUILD)).hasValue(0x586CE18L);
    }

    @Test
    void medicalAndTrainingUseTheirIndependentlyVerifiedRoots() {
        assertThat(NativeModuleProfile.supportsFitness(PROFILE)).isTrue();
        assertThat(PlayerMatchLoadLayout.forModule(PROFILE).managerRva()).isEqualTo(0x586F868L);
        assertThat(PlayerMedicalAssessmentLayout.forModule(PROFILE).pathVtableRva()).isEqualTo(0x52A3528L);
        assertThat(PlayerMedicalStaffLayout.forModule(PROFILE).roleGetterRva()).isEqualTo(0x31E810L);
        assertThat(PlayerTrainingSelectionLayout.forModule(PROFILE).codeAnchors()).hasSize(4);
        assertThat(NativeModuleProfile.rva(PROFILE, 0x56F5D08))
                .isNotEqualTo(NativeModuleProfile.rva(NativeModuleProfile.STEAM_26620374_SHA256, 0x56F5D08));
        assertThat(NativeModuleProfile.mapsRva(PROFILE, 0x123456)).isFalse();
        assertThatThrownBy(() -> NativeModuleProfile.rva(PROFILE, 0x123456))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not verified");
    }
}
