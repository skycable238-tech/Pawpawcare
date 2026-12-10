package com.pawcare.core;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Repository layer. Every document is a map that includes its own "id". */
public interface Store {
    Map<String, Object> get(String collection, String id);
    List<Map<String, Object>> list(String collection);
    List<Map<String, Object>> findBy(String collection, String field, Object value);
    void put(String collection, Map<String, Object> doc);
    void delete(String collection, String id);

    /** Runs atomically. All reads must happen before the first write. */
    <T> T transaction(Function<Store, T> work);
}
