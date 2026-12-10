package com.pawcare.store;

import com.google.cloud.firestore.*;
import com.pawcare.core.ApiException;
import com.pawcare.core.Store;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

public class FirestoreStore implements Store {
    private final Firestore db;

    public FirestoreStore(Firestore db) { this.db = db; }

    @Override
    public Map<String, Object> get(String collection, String id) {
        return copy(await(db.collection(collection).document(id).get()).getData());
    }

    @Override
    public List<Map<String, Object>> list(String collection) {
        return rows(await(db.collection(collection).get()));
    }

    @Override
    public List<Map<String, Object>> findBy(String collection, String field, Object value) {
        return rows(await(db.collection(collection).whereEqualTo(field, value).get()));
    }

    @Override
    public void put(String collection, Map<String, Object> doc) {
        await(db.collection(collection).document((String) doc.get("id")).set(doc));
    }

    @Override
    public void delete(String collection, String id) {
        await(db.collection(collection).document(id).delete());
    }

    @Override
    public <T> T transaction(Function<Store, T> work) {
        return await(db.runTransaction(tx -> work.apply(new InTransaction(tx))));
    }

    private class InTransaction implements Store {
        private final Transaction tx;

        InTransaction(Transaction tx) { this.tx = tx; }

        public Map<String, Object> get(String collection, String id) {
            return copy(await(tx.get(db.collection(collection).document(id))).getData());
        }

        public List<Map<String, Object>> list(String collection) {
            return rows(await(tx.get((Query) db.collection(collection))));
        }

        public List<Map<String, Object>> findBy(String collection, String field, Object value) {
            return rows(await(tx.get(db.collection(collection).whereEqualTo(field, value))));
        }

        public void put(String collection, Map<String, Object> doc) {
            tx.set(db.collection(collection).document((String) doc.get("id")), doc);
        }

        public void delete(String collection, String id) {
            tx.delete(db.collection(collection).document(id));
        }

        public <T> T transaction(Function<Store, T> work) { return work.apply(this); }
    }

    private static Map<String, Object> copy(Map<String, Object> data) {
        return data == null ? null : new LinkedHashMap<>(data);
    }

    private static List<Map<String, Object>> rows(QuerySnapshot snapshot) {
        return snapshot.getDocuments().stream().map(d -> copy(d.getData())).toList();
    }

    private static <T> T await(com.google.api.core.ApiFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            for (Throwable c = e; c != null; c = c.getCause())
                if (c instanceof ApiException api) throw api;
            throw new IllegalStateException(e);
        }
    }
}
