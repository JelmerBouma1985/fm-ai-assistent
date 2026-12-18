package com.github.fmaiassistent.exporter;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SnapshotRowTest {
    @Test void packedAttributesPreserveUnsignedIndicesAndFallbackValues() {
        var fields = java.util.stream.IntStream.range(0, 140).mapToObj(i -> "f" + i).toList();
        var row = new SnapshotRow(new SnapshotRow.Schema(fields, Set.of("f0", "f1", "f2")));
        row.put("f139", 1000);
        row.put("f0", 0);
        row.put("f1", 253);
        row.put("f2", null);
        assertThat(row.keySet()).containsExactly("f139", "f0", "f1", "f2");
        assertThat(row.remove("f1")).isEqualTo(253);
        assertThat(row).doesNotContainKey("f1").containsEntry("f0", 0).containsEntry("f2", null);
        row.put("f1", 255);
        assertThat(row.values()).containsExactly(1000, 0, null, 255);
    }

    @Test void matchesLinkedHashMapForOrderedNullableAndDynamicFields() {
        var row = new SnapshotRow(new SnapshotRow.Schema(List.of("a", "b", "c")));
        var expected = new LinkedHashMap<String, Object>();
        var random = new Random(42);
        List<String> keys = Arrays.asList("a", "b", "c", "extra", null);
        for (int i = 0; i < 2000; i++) {
            String key = keys.get(random.nextInt(keys.size()));
            Integer value = random.nextBoolean() ? null : random.nextInt(100);
            switch (random.nextInt(6)) {
                case 0 -> assertThat(row.put(key, value)).isEqualTo(expected.put(key, value));
                case 1 -> assertThat(row.remove(key)).isEqualTo(expected.remove(key));
                case 2 -> assertThat(row.putIfAbsent(key, value)).isEqualTo(expected.putIfAbsent(key, value));
                case 3 -> assertThat(row.compute(key, (k, v) -> value)).isEqualTo(expected.compute(key, (k, v) -> value));
                case 4 -> assertThat(row.merge(key, 1, (a, b) -> (Integer) a + (Integer) b))
                        .isEqualTo(expected.merge(key, 1, (a, b) -> (Integer) a + (Integer) b));
                default -> {
                    if (!row.isEmpty()) {
                        var actual = row.entrySet().iterator();
                        var original = expected.entrySet().iterator();
                        assertThat(actual.next().setValue(value)).isEqualTo(original.next().setValue(value));
                        actual.remove(); original.remove();
                    }
                }
            }
            assertThat(row).isEqualTo(expected);
            assertThat(row.hashCode()).isEqualTo(expected.hashCode());
            assertThat(new ArrayList<>(row.keySet())).isEqualTo(new ArrayList<>(expected.keySet()));
            assertThat(new ArrayList<>(row.values())).isEqualTo(new ArrayList<>(expected.values()));
            assertThat(row.containsKey(key)).isEqualTo(expected.containsKey(key));
        }
        row.clear(); expected.clear();
        assertThat(row).isEqualTo(expected);
        row.put("a", null);
        assertThat(row).containsKey("a").containsEntry("a", null).hasSize(1);
        assertThat(row.containsKey("b")).isFalse();
        assertThat(row.get(123)).isNull();
    }

    @Test void entriesAreLiveAndIterationIsFailFastOnStructuralChanges() {
        var row = new SnapshotRow(new SnapshotRow.Schema(List.of("a", "b")));
        row.put("a", 1);
        var iterator = row.entrySet().iterator();
        var entry = iterator.next();
        row.put("a", 2);
        assertThat(entry.getValue()).isEqualTo(2);
        row.put("b", 3);
        assertThatThrownBy(iterator::next).isInstanceOf(ConcurrentModificationException.class);
        assertThat(row.entrySet().remove(Map.entry("a", 2))).isTrue();
        assertThat(row).containsOnlyKeys("b");
    }

    @Test void serializesTheSamePublicMapShape() {
        var row = new SnapshotRow(new SnapshotRow.Schema(List.of("condition", "name")));
        row.put("name", "Player"); row.put("condition", null); row.put("_contracts", List.of());
        var expected = new LinkedHashMap<String, Object>();
        expected.put("name", "Player"); expected.put("condition", null); expected.put("_contracts", List.of());
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        assertThat(mapper.writeValueAsString(row)).isEqualTo(mapper.writeValueAsString(expected));
    }
}
