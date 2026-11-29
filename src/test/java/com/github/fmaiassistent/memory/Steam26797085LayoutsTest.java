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
            assertThat(identity.path("roots").size()).isEqualTo(31);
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
    void changedCalculationCodeCannotReuseThePreviousBuildsMedicalAndTrainingRoots() {
        assertThat(NativeModuleProfile.supportsFitness(PROFILE)).isFalse();
        assertThat(NativeModuleProfile.mapsRva(PROFILE, 0x56F5D08)).isFalse();
        assertThatThrownBy(() -> NativeModuleProfile.rva(PROFILE, 0x56F5D08))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not verified");
        assertThatThrownBy(() -> PlayerMedicalAssessmentLayout.forModule(PROFILE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PlayerTrainingSelectionLayout.forModule(PROFILE))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
