package com.pawcare;

import com.pawcare.core.Store;
import java.util.*;
import java.util.function.Function;

/** In-memory Store used only for tests. The application itself uses Firestore. */
class MemoryStore implements Store {
    private final Map<String, Map<String, Map<String, Object>>> data = new HashMap<>();

    private Map<String, Map<String, Object>> col(String c) { return data.computeIfAbsent(c, k -> new LinkedHashMap<>()); }

    public synchronized Map<String, Object> get(String c, String id) {
        Map<String, Object> d = col(c).get(id);
        return d == null ? null : new LinkedHashMap<>(d);
    }

    public synchronized List<Map<String, Object>> list(String c) {
        return col(c).values().stream().<Map<String, Object>>map(LinkedHashMap::new).toList();
    }

    public synchronized List<Map<String, Object>> findBy(String c, String field, Object value) {
        return list(c).stream().filter(d -> Objects.equals(d.get(field), value)).toList();
    }

    public synchronized void put(String c, Map<String, Object> d) { col(c).put((String) d.get("id"), new LinkedHashMap<>(d)); }

    public synchronized void delete(String c, String id) { col(c).remove(id); }

    public synchronized <T> T transaction(Function<Store, T> work) { return work.apply(this); }
}
