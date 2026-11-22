package com.github.fmaiassistent.exporter;

import java.util.*;

/** Compact ordered map: shared field indices replace a hash node for each attribute in every person. */
final class SnapshotRow extends AbstractMap<String, Object> {
    private static final Object ABSENT = new Object();
    private final Schema schema;
    private final Object[] values;
    private final List<String> order;
    private Map<String, Object> extra;

    static final class Schema {
        private final Map<String, Integer> indices;
        Schema(List<String> fields, String... additional) {
            var indices = new HashMap<String, Integer>();
            for (String field : java.util.stream.Stream.concat(fields.stream(), Arrays.stream(additional)).toList())
                indices.computeIfAbsent(Objects.requireNonNull(field), key -> indices.size());
            this.indices = Collections.unmodifiableMap(indices);
        }
    }

    SnapshotRow(Schema schema) {
        this.schema = schema;
        values = new Object[schema.indices.size()];
        Arrays.fill(values, ABSENT);
        order = new ArrayList<>(values.length);
    }

    @Override public int size() { return order.size(); }
    @Override public boolean containsKey(Object key) {
        Integer index = schema.indices.get(key);
        return index == null ? extra != null && extra.containsKey(key) : values[index] != ABSENT;
    }
    @Override public Object get(Object key) {
        Integer index = schema.indices.get(key);
        Object value = index == null ? extra == null ? null : extra.get(key) : values[index];
        return value == ABSENT ? null : value;
    }
    @Override public Object put(String key, Object value) {
        Integer index = schema.indices.get(key);
        if (index == null) {
            if (extra == null) extra = new HashMap<>();
            if (!extra.containsKey(key)) order.add(key);
            return extra.put(key, value);
        }
        Object previous = values[index];
        if (previous == ABSENT) order.add(key);
        values[index] = value;
        return previous == ABSENT ? null : previous;
    }
    @Override public Object remove(Object key) {
        if (!containsKey(key)) return null;
        Object previous = get(key);
        removeValue(key);
        order.remove(key);
        return previous;
    }
    private void removeValue(Object key) {
        Integer index = schema.indices.get(key);
        if (index == null) extra.remove(key); else values[index] = ABSENT;
    }
    @Override public void clear() {
        Arrays.fill(values, ABSENT);
        order.clear();
        if (extra != null) extra.clear();
    }
    @Override public Set<Entry<String, Object>> entrySet() {
        return new AbstractSet<>() {
            @Override public int size() { return SnapshotRow.this.size(); }
            @Override public void clear() { SnapshotRow.this.clear(); }
            @Override public Iterator<Entry<String, Object>> iterator() {
                var keys = order.iterator();
                return new Iterator<>() {
                    private String current;
                    @Override public boolean hasNext() { return keys.hasNext(); }
                    @Override public Entry<String, Object> next() {
                        current = keys.next();
                        return new RowEntry(current);
                    }
                    @Override public void remove() {
                        keys.remove();
                        removeValue(current);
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
