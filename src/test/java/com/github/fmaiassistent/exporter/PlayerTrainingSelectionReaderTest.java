package com.github.fmaiassistent.exporter;

import com.github.fmaiassistent.memory.MemoryRegion;
import com.github.fmaiassistent.memory.NativeModuleProfile;
import com.github.fmaiassistent.memory.PlayerTrainingSelectionLayout;
import com.github.fmaiassistent.memory.ProcessMemoryReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class PlayerTrainingSelectionReaderTest {
    @ParameterizedTest
    @ValueSource(strings = {NativeModuleProfile.STEAM_26797085_SHA256, NativeModuleProfile.STEAM_27154886_SHA256,
            NativeModuleProfile.STEAM_27314995_SHA256})
    void updatedBuildSelectsTheSameRolesAndAttributesAsTheNativeSelector(String profile) throws Exception {
        var layout = PlayerTrainingSelectionLayout.forModule(profile);
        String build = NativeModuleProfile.STEAM_27314995_SHA256.equals(profile) ? "27314995"
                : NativeModuleProfile.STEAM_27154886_SHA256.equals(profile) ? "27154886" : "26797085";
        try (var input = getClass().getResourceAsStream("/fm27/player-training-selection-" + build + "-oracle.json")) {
            byte[] bytes = input.readNBytes(262_145);
            assertThat(bytes.length).isLessThanOrEqualTo(262_144);
            var fixture = JsonMapper.builder().build().readTree(bytes);
            assertThat(fixture.path("moduleSha256").asString()).isEqualTo(profile);
            var memory = new Memory(0x100000L, 0x140000000L);
            memory.put(memory.player + layout.attributeBase(), new byte[layout.firstAttribute() + 54]);
            for (var anchor : fixture.path("anchors")) memory.put(memory.module + Long.decode(anchor.path("rva").asString()),
                    HexFormat.of().parseHex(anchor.path("hex").asString()));
            memory.put(memory.module + layout.positionRolesRva(), HexFormat.of().parseHex(fixture.path("positionRolesHex").asString()));
            byte[] ids = HexFormat.of().parseHex(fixture.path("attributeIDsHex").asString());
            memory.put(0x200000L, ids);
            memory.put(memory.module + layout.attributesBeginRva(), java.nio.ByteBuffer.allocate(16)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN).putLong(0x200000L).putLong(0x200000L + ids.length).array());
            assertThat(fixture.path("selectionVectors").size()).isEqualTo(64);
            int index = 0;
            for (var vector : fixture.path("selectionVectors")) {
                memory.put(memory.player + layout.positions(), HexFormat.of().parseHex(vector.path("positions").asString()));
                memory.put(memory.player + layout.attributeBase() + layout.firstAttribute(),
                        HexFormat.of().parseHex(vector.path("attributes").asString()));
                memory.put(memory.player + layout.currentAbility(), java.nio.ByteBuffer.allocate(2)
                        .order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort((short) vector.path("ca").asInt()).array());
                memory.put(memory.player + layout.cachedAbility(), new byte[]{(byte) vector.path("cached").asInt()});
                var result = new PlayerTrainingSelectionReader(layout, profile)
                        .read(memory, memory.player, memory.module, vector.path("mask").asInt());
                assertThat(result.roleBit()).as("native selected-role vector %s", index++)
                        .isEqualTo(vector.path("selectedRole").asLong());
                int[] expected = new int[vector.path("selectedAttributes").size()];
                for (int i = 0; i < expected.length; i++) expected[i] = vector.path("selectedAttributes").get(i).asInt();
                assertThat(result.nativeAttributeIDs()).containsExactly(expected);
            }
            memory.bytes.put(memory.module + layout.codeAnchors().getFirst().rva(), (byte) 0);
            assertThatThrownBy(() -> new PlayerTrainingSelectionReader(layout, profile)
                    .read(memory, memory.player, memory.module, 128))
                    .isInstanceOf(IOException.class).hasMessageContaining("native code anchor");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeModuleProfile.STEAM_26797085_SHA256, NativeModuleProfile.STEAM_27154886_SHA256,
            NativeModuleProfile.STEAM_27314995_SHA256})
    void updatedBuildMatchesSixHundredOfflineNativeAbilityCalculations(String profile) throws Exception {
        String build = NativeModuleProfile.STEAM_27314995_SHA256.equals(profile) ? "27314995"
                : NativeModuleProfile.STEAM_27154886_SHA256.equals(profile) ? "27154886" : "26797085";
        try (var input = getClass().getResourceAsStream("/fm27/player-training-selection-" + build + "-oracle.json")) {
            byte[] bytes = input.readNBytes(262_145);
            assertThat(bytes.length).isLessThanOrEqualTo(262_144);
            var fixture = JsonMapper.builder().build().readTree(bytes);
            assertThat(fixture.path("moduleSha256").asString()).isEqualTo(profile);
            try (var classifiers = getClass().getResourceAsStream("/fm27/player-training-role-classifiers.tsv")) {
                byte[] tables = classifiers.readNBytes(16_385);
                assertThat(tables.length).isLessThanOrEqualTo(16_384);
                int count = 0;
                for (String line : new String(tables, java.nio.charset.StandardCharsets.US_ASCII).split("\\R")) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] fields = line.split("\\t");
                    assertThat(fixture.path("classifiers").path(fields[0]).asString()).isEqualTo(fields[1]);
                    count++;
                }
                assertThat(count).isEqualTo(50);
                assertThat(fixture.path("classifiers").size()).isEqualTo(count);
            }
            assertThat(fixture.path("vectors").size()).isEqualTo(600);
            int index = 0;
            for (var vector : fixture.path("vectors")) {
                int bit = vector.path("bit").asInt(), position = vector.path("position").asInt();
                var classifier = fixture.path("classifiers").path(String.valueOf(bit));
                byte[] importance = classifier.isMissingNode() ? HexFormat.of().parseHex("ff".repeat(54))
                        : HexFormat.of().parseHex(classifier.asString());
                int actual = PlayerTrainingSelectionReader.ability(
                        HexFormat.of().parseHex(vector.path("attributes").asString()), 0,
                        HexFormat.of().parseHex(vector.path("positions").asString()),
                        vector.path("ca").asInt(), vector.path("cached").asInt(), 1L << bit, 1 << position,
                        PlayerTrainingSelectionLayout.positionAttributeIndex(position), importance, false);
                assertThat(actual).as("native ability vector %s", index++).isEqualTo(vector.path("expected").asInt());
            }
        }
    }

    @Test void currentBuildUsesUpdatedPartnerPositionsWithoutTheLegacyLowFamiliarityPenalty() {
        byte[] attrs = new byte[54]; Arrays.fill(attrs, (byte) 100);
        byte[] importance = new byte[54]; Arrays.fill(importance, (byte) -1);
        importance[0] = 0;
        int[][] partners = {{6,2}, {10,13}, {13,6}, {16,3}, {17,7}, {27,10}, {33,9}};
        for (var partner : partners) {
            byte[] positions = new byte[15]; positions[0] = 12; positions[partner[1]] = 20;
            assertThat(PlayerTrainingSelectionReader.ability(attrs,0,positions,100,0,
                    1L << partner[0], 8, 0, importance,true)).as("role bit %s",partner[0]).isEqualTo(192);
        }
        byte[] positions = new byte[15]; positions[0] = 12; positions[10] = 14;
        assertThat(PlayerTrainingSelectionReader.ability(attrs,0,positions,100,0,
                1L << 40,8,0,importance,true)).isEqualTo(166);
        assertThat(PlayerTrainingSelectionReader.ability(attrs,0,positions,100,0,
                1L << 40,8,0,importance,false)).isEqualTo(112);
    }

    @Test void replaysCapturedNativeRoleClassifiersAndPlayerAbility() throws Exception {
        var memory = captured();
        var result = new PlayerTrainingSelectionReader().read(memory, memory.player, memory.module, 128);
        assertThat(result.roleBit()).isEqualTo(65536);
        assertThat(result.nativeAttributeIDs()).hasSize(20).contains(16,17,21);
        var ids = result.nativeAttributeIDs(); ids[0] = -1;
        assertThat(result.nativeAttributeIDs()[0]).isNotNegative();
    }

    @Test void alteredNativeCodeAndOutOfRangeAttributesFailClosed() throws Exception {
        var memory = captured();
        memory.bytes.put(memory.module + 0x46F1A80, (byte) 0);
        var corruptCode = memory;
        assertThatThrownBy(() -> new PlayerTrainingSelectionReader().read(corruptCode, corruptCode.player, corruptCode.module, 128))
                .isInstanceOf(IOException.class).hasMessageContaining("native code anchor");
        memory = captured();
        memory.bytes.put(memory.player + 0x15F, (byte) 101);
        var bad = memory;
        assertThatThrownBy(() -> new PlayerTrainingSelectionReader().read(bad, bad.player, bad.module, 128))
                .isInstanceOf(IOException.class).hasMessageContaining("attribute range anchor");
    }

    @Test void eachShiftedMemberRejectsTheSameCapturedFixture() throws Exception {
        var memory = captured();
        var layout = PlayerTrainingSelectionLayout.current();
        var components = layout.getClass().getRecordComponents();
        for (int changed = 0; changed < components.length - 1; changed++) {
            var types = new Class<?>[components.length];
            var values = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                types[i] = components[i].getType();
                Object value = components[i].getAccessor().invoke(layout);
                if (i == changed) {
                    if (value instanceof Long number) value = Long.valueOf(number + 1);
                    else value = Integer.valueOf((Integer) value + 1);
                }
                values[i] = value;
            }
            var shifted = layout.getClass().getDeclaredConstructor(types).newInstance(values);
            assertThatThrownBy(() -> new PlayerTrainingSelectionReader(shifted).read(memory, memory.player, memory.module, 128))
                    .isInstanceOf(IOException.class).hasMessageContaining("layout anchor");
        }
        for (int i = 0; i < layout.codeAnchors().size(); i++) {
            var anchors = new ArrayList<>(layout.codeAnchors());
            var old = anchors.get(i);
            anchors.set(i, new PlayerTrainingSelectionLayout.CodeAnchor(old.rva()+1,old.bytes(),old.sha256()));
            var shifted = new PlayerTrainingSelectionLayout(layout.positionRolesRva(),layout.attributesBeginRva(),
                    layout.attributesEndRva(),layout.positions(),layout.attributeBase(),layout.firstAttribute(),
                    layout.currentAbility(),layout.cachedAbility(),anchors);
            assertThatThrownBy(() -> new PlayerTrainingSelectionReader(shifted).read(memory,memory.player,memory.module,128))
                    .isInstanceOf(IOException.class).hasMessageContaining("layout anchor");
        }
    }

    @Test void nativeWeightingAndRoleMinimumAbilityArePreserved() {
        byte[] attrs = new byte[54]; Arrays.fill(attrs,(byte)50);
        byte[] positions = new byte[15]; Arrays.fill(positions,(byte)20);
        byte[] importance = new byte[54]; Arrays.fill(importance,(byte)-1);
        importance[0]=0; importance[1]=1;
        assertThat(PlayerTrainingSelectionReader.ability(attrs,0,positions,110,100,1,1,0,importance)).isEqualTo(110);
        assertThat(PlayerTrainingSelectionReader.ability(attrs,0,positions,110,100,1L<<20,1,0,importance)).isEqualTo(55);
        importance[0]=2; importance[1]=-1;
        assertThat(PlayerTrainingSelectionReader.ability(attrs,0,positions,120,100,1,1,0,importance)).isEqualTo(120);
    }

    @Test void explicitPersonalRoleBypassesDefaultRoleScoringIncludingExcludedRoles() throws Exception {
        var memory = captured();
        var reader = new PlayerTrainingSelectionReader();
        var explicit = reader.read(memory, memory.player, memory.module, 128, 1L << 20);
        assertThat(explicit.roleBit()).isEqualTo(1L << 20);
        assertThat(explicit.nativeAttributeIDs()).isNotEmpty().doesNotContain(15);
        assertThat(reader.read(memory, memory.player, memory.module, 128).roleBit()).isEqualTo(65536);
        assertThatThrownBy(() -> reader.read(memory, memory.player, memory.module, 128, 3L))
                .isInstanceOf(IOException.class).hasMessageContaining("role range anchor");
    }

    private static Memory captured() throws Exception {
        try(var stream=PlayerTrainingSelectionReaderTest.class.getResourceAsStream("/fm27/player-training-selection-captured.json")) {
            assertThat(stream).isNotNull();
            byte[] bytes=stream.readNBytes(262145); assertThat(bytes.length).isLessThanOrEqualTo(262144);
            var json=JsonMapper.builder().build().readTree(bytes);
            var memory=new Memory(json.path("player").asLong(),json.path("module").asLong());
            json.path("memory").properties().forEach(entry->{
                long address=Long.parseLong(entry.getKey().split(":")[0]);
                byte[] data=HexFormat.of().parseHex(entry.getValue().asString());
                for(int i=0;i<data.length;i++) memory.bytes.put(address+i,data[i]);
            });
            return memory;
        }
    }
    private static class Memory implements ProcessMemoryReader {
        final long player,module; final Map<Long,Byte> bytes=new HashMap<>();
        Memory(long player,long module){this.player=player;this.module=module;}
        void put(long address, byte[] data) {
            for (int i = 0; i < data.length; i++) bytes.put(address + i, data[i]);
        }
        public int pid(){return 22232;}
        public byte[] readBytes(long at,int size)throws IOException {
            byte[] result=new byte[size];
            for(int i=0;i<size;i++) {
                Byte value=bytes.get(at+i);
                if(value==null)throw new IOException("Uncaptured selection byte "+Long.toHexString(at+i));
                result[i]=value;
            }
            return result;
        }
        public List<MemoryRegion> maps(){return List.of();}
        public void close(){}
    }
}
