package com.github.fmaiassistent.exporter;

import java.util.*;

/** Compact ordered map: shared field indices replace a hash node for each attribute in every person. */
final class SnapshotRow extends AbstractMap<String, Object> {
    private static final Object ABSENT = new Object();
    private final Schema schema;
    private final Object[] values;
    // First schema.size bytes hold insertion order. Remaining bytes store small attributes.
    private final byte[] packed;
    private int size;
    private int changes;
    private LinkedHashMap<String, Object> expanded;

    static final class Schema {
        private final Map<String, Integer> indices;
        private final String[] names;
        private final int objectCount;

        Schema(List<String> fields, String... additional) {
            this(fields, Set.of(), additional);
        }

        Schema(List<String> fields, Set<String> attributes, String... additional) {
            var keys = new LinkedHashSet<>(fields);
            Collections.addAll(keys, additional);
            var ordered = new ArrayList<String>(keys.size());
            for (String key : keys) if (!attributes.contains(key)) ordered.add(key);
            objectCount = ordered.size();
            for (String key : keys) if (attributes.contains(key)) ordered.add(key);
            names = ordered.toArray(String[]::new);
            indices = new HashMap<>(names.length * 2);
            for (int i = 0; i < names.length; i++) indices.put(Objects.requireNonNull(names[i]), i);
        }
    }

    SnapshotRow(Schema schema) {
        this.schema = schema;
        values = new Object[schema.objectCount];
        Arrays.fill(values, ABSENT);
        packed = new byte[schema.names.length + schema.names.length - schema.objectCount];
        if (schema.names.length > 256) expanded = new LinkedHashMap<>();
    }

    @Override public int size() { return expanded == null ? size : expanded.size(); }

    // Attribute codes 0 and 1 distinguish missing and explicit null.
    private Object valueAt(int index) {
        if (index < values.length) {
            Object value = values[index];
            return value instanceof BinaryField binary ? HexFormat.of().formatHex(binary.bytes()) : value;
        }
        int code = Byte.toUnsignedInt(packed[schema.names.length + index - values.length]);
        return switch (code) {
            case 0 -> ABSENT;
            case 1 -> null;
            default -> code - 2;
        };
    }

    private record BinaryField(byte[] bytes) { }

    void putBinary(String key, byte[] bytes, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, bytes.length);
        Integer index = schema.indices.get(key);
        if (expanded != null || index == null || index >= values.length) {
            put(key, HexFormat.of().formatHex(bytes, offset, offset + length));
        } else {
            put(key, new BinaryField(Arrays.copyOfRange(bytes, offset, offset + length)));
        }
    }

    @Override public boolean containsKey(Object key) {
        if (expanded != null) return expanded.containsKey(key);
        Integer index = schema.indices.get(key);
        return index != null && valueAt(index) != ABSENT;
    }

    @Override public Object get(Object key) {
        if (expanded != null) return expanded.get(key);
        Integer index = schema.indices.get(key);
        Object value = index == null ? ABSENT : valueAt(index);
        return value == ABSENT ? null : value;
    }

    private String keyAt(int position) {
        return schema.names[Byte.toUnsignedInt(packed[position])];
    }

    @Override public Object put(String key, Object value) {
        if (expanded != null) return expanded.put(key, value);
        Integer index = schema.indices.get(key);
        if (index == null || (index >= values.length && value != null
                && !(value instanceof Integer number && number >= 0 && number <= 253))) {
            // Preserve full Map behavior for extensions and out-of-range values.
            expanded = new LinkedHashMap<>();
            for (int i = 0; i < size; i++) {
                int slot = Byte.toUnsignedInt(packed[i]);
                expanded.put(schema.names[slot], valueAt(slot));
            }
            Arrays.fill(values, ABSENT);
            changes++;
            return expanded.put(key, value);
        }
        Object previous = valueAt(index);
        if (previous == ABSENT) {
            packed[size++] = index.byteValue();
            changes++;
        }
        if (index < values.length) values[index] = value;
        else packed[schema.names.length + index - values.length] = value == null ? 1 : (byte) ((int) value + 2);
        return previous == ABSENT ? null : previous;
    }

    @Override public Object remove(Object key) {
        if (expanded != null) return expanded.remove(key);
        Integer index = schema.indices.get(key);
        if (index == null) return null;
        Object previous = valueAt(index);
        if (previous == ABSENT) return null;
        int position = 0;
        while (packed[position] != index.byteValue()) position++;
        size--;
        System.arraycopy(packed, position + 1, packed, position, size - position);
        if (index < values.length) values[index] = ABSENT;
        else packed[schema.names.length + index - values.length] = 0;
        changes++;
        return previous;
    }

    @Override public void clear() {
        if (expanded != null) expanded.clear();
        Arrays.fill(values, ABSENT);
        Arrays.fill(packed, (byte) 0);
        size = 0;
        changes++;
    }

    @Override public Set<Entry<String, Object>> entrySet() {
        return new AbstractSet<>() {
            @Override public int size() { return SnapshotRow.this.size(); }
            @Override public void clear() { SnapshotRow.this.clear(); }
            @Override public Iterator<Entry<String, Object>> iterator() {
                if (expanded != null) return expanded.entrySet().iterator();
                return new Iterator<>() {
                    private int expected = changes;
                    private int cursor;
                    private boolean removable;
                    @Override public boolean hasNext() { return cursor < size; }
                    @Override public Entry<String, Object> next() {
                        if (changes != expected) throw new ConcurrentModificationException();
                        if (!hasNext()) throw new NoSuchElementException();
                        removable = true;
                        return new RowEntry(keyAt(cursor++));
                    }
                    @Override public void remove() {
                        if (!removable) throw new IllegalStateException();
                        if (changes != expected) throw new ConcurrentModificationException();
                        SnapshotRow.this.remove(keyAt(--cursor));
                        expected = changes;
                        removable = false;
                    }
                };
            }
        };
    }
    private final class RowEntry implements Entry<String, Object> {
        private final String key;
        RowEntry(String key) { this.key = key; }
        @Override public String getKey() { return key; }
        @Override public Object getValue() { return get(key); }
        @Override public Object setValue(Object value) { return put(key, value); }
        @Override public boolean equals(Object other) {
            return other instanceof Entry<?, ?> entry && Objects.equals(key, entry.getKey())
                    && Objects.equals(getValue(), entry.getValue());
        }
        @Override public int hashCode() { return Objects.hashCode(key) ^ Objects.hashCode(getValue()); }
        @Override public String toString() { return key + "=" + getValue(); }
    }
}
