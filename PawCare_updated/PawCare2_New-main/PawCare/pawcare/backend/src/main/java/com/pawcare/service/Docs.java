package com.pawcare.service;

import com.pawcare.core.ApiException;
import com.pawcare.core.Store;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

final class Docs {
    private Docs() {}

    static Map<String, Object> create() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", UUID.randomUUID().toString().replace("-", ""));
        return m;
    }

    static Map<String, Object> require(Store store, String collection, String id, String name) {
        Map<String, Object> doc = id == null || id.isBlank() ? null : store.get(collection, id);
        if (doc == null) throw new ApiException(404, name + " not found.");
        return doc;
    }

    static void allow(Map<String, Object> user, String... roles) {
        for (String r : roles) if (r.equals(user.get("role"))) return;
        throw new ApiException(403, "You do not have access to this action.");
    }
}
