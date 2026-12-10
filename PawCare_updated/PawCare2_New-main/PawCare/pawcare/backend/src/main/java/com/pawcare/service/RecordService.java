package com.pawcare.service;

import com.pawcare.core.*;
import java.time.*;
import java.util.*;

/** Pet medical history, plus the images kept in Cloudinary (pet photos and scanned vaccination cards). */
public class RecordService {
    private static final int MAX_IMAGE_CHARS = 7_000_000; // about 5 MB once decoded

    private final Store store;
    private final ClinicService clinic;
    private final ImageStore images;
    private final Clock clock;

    public RecordService(Store store, ClinicService clinic, ImageStore images, Clock clock) {
        this.store = store;
        this.clinic = clinic;
        this.images = images;
        this.clock = clock;
    }

    /** Owners see their own pets' history; vets and admins see any pet's. */
    public Map<String, Object> history(Map<String, Object> user, String petId) {
        Map<String, Object> pet = clinic.ownedPet(user, petId);
        List<Map<String, Object>> records = store.findBy("records", "petId", petId).stream()
                .sorted(Comparator.comparing((Map<String, Object> r) -> (String) r.get("date")).reversed()).toList();
        return Map.of("pet", pet, "records", records);
    }

    public Map<String, Object> add(Map<String, Object> user, String petId, Map<String, Object> body) {
        Docs.allow(user, "VET", "ADMIN");
        clinic.ownedPet(user, petId);
        Map<String, Object> record = Docs.create();
        record.put("petId", petId);
        record.put("createdAt", clock.instant().toString());
        return save(user, record, body);
    }

    public Map<String, Object> update(Map<String, Object> user, String id, Map<String, Object> body) {
        Docs.allow(user, "VET", "ADMIN");
        return save(user, Docs.require(store, "records", id, "Record"), body);
    }

    public void delete(Map<String, Object> user, String id) {
        Docs.allow(user, "ADMIN");
        Docs.require(store, "records", id, "Record");
        store.delete("records", id);
    }

    private Map<String, Object> save(Map<String, Object> user, Map<String, Object> record, Map<String, Object> body) {
        Input in = new Input(body);
        String type = in.oneOf("type", "VACCINATION", "TREATMENT", "PRESCRIPTION", "NOTE");
        String title = in.text("title", 80);
        String details = in.optional("details", 1000);
        LocalDate date = in.date("date");
        if (date != null && date.isAfter(LocalDate.now(clock))) in.error("date", "Date cannot be in the future.");
        LocalDate due = null;
        if ("VACCINATION".equals(type) && !in.optional("nextDueDate", 10).isEmpty()) {
            due = in.date("nextDueDate");
            if (due != null && date != null && !due.isAfter(date)) in.error("nextDueDate", "Must be after the record date.");
        }
        in.check();
        record.put("type", type);
        record.put("title", title);
        record.put("details", details);
        record.put("date", date.toString());
        record.put("nextDueDate", due == null ? "" : due.toString());
        record.put("updatedBy", user.get("fullName"));
        record.put("updatedAt", clock.instant().toString());
        store.put("records", record);
        return record;
    }

    public Map<String, Object> petPhoto(Map<String, Object> user, String petId, Map<String, Object> body) {
        Docs.allow(user, "OWNER", "ADMIN");
        Map<String, Object> pet = clinic.ownedPet(user, petId);
        pet.put("photoUrl", upload(body, "pawcare/pets"));
        store.put("pets", pet);
        return pet;
    }

    public Map<String, Object> vaccinationCard(Map<String, Object> user, String recordId, Map<String, Object> body) {
        Docs.allow(user, "VET", "ADMIN");
        Map<String, Object> record = Docs.require(store, "records", recordId, "Record");
        if (!"VACCINATION".equals(record.get("type"))) throw new ApiException(409, "Cards belong to vaccination records.");
        record.put("cardUrl", upload(body, "pawcare/cards"));
        store.put("records", record);
        return record;
    }

    private String upload(Map<String, Object> body, String folder) {
        if (!images.enabled()) throw new ApiException(503, "Image upload is not set up yet.");
        String image = String.valueOf(body.getOrDefault("image", ""));
        if (!image.startsWith("data:image/jpeg;base64,") && !image.startsWith("data:image/png;base64,")
                && !image.startsWith("data:image/webp;base64,"))
            throw new ApiException(400, "Choose a JPG, PNG or WEBP image.");
        if (image.length() > MAX_IMAGE_CHARS) throw new ApiException(400, "The image must be 5 MB or smaller.");
        try {
            return images.upload(image, folder);
        } catch (IllegalStateException e) {
            System.getLogger(RecordService.class.getName()).log(System.Logger.Level.ERROR, e.getMessage());
            throw new ApiException(502, "The image could not be uploaded. Please try again.");
        }
    }

    /** The latest record per pet and vaccine that has a next due date; a newer shot replaces the older one. */
    static Collection<Map<String, Object>> currentVaccinations(Store store) {
        Map<String, Map<String, Object>> latest = new LinkedHashMap<>();
        for (Map<String, Object> r : store.findBy("records", "type", "VACCINATION")) {
            String key = r.get("petId") + "|" + String.valueOf(r.get("title")).toLowerCase(Locale.ROOT);
            latest.merge(key, r, (a, b) -> ((String) a.get("date")).compareTo((String) b.get("date")) >= 0 ? a : b);
        }
        return latest.values().stream().filter(r -> !String.valueOf(r.get("nextDueDate")).isEmpty()).toList();
    }
}
