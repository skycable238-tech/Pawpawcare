package com.pawcare.service;

import com.pawcare.core.*;
import java.time.*;
import java.util.*;

/** Pets, clinic services and veterinarian working hours. */
public class ClinicService {
    static final List<String> DAYS = Arrays.stream(DayOfWeek.values()).map(Enum::name).toList();

    private final Store store;
    private final Clock clock;

    public ClinicService(Store store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    // ---- pets ----

    public List<Map<String, Object>> pets(Map<String, Object> user) {
        List<Map<String, Object>> pets = "OWNER".equals(user.get("role"))
                ? store.findBy("pets", "ownerId", user.get("id")) : store.list("pets");
        return pets.stream().map(this::petView)
                .sorted(Comparator.comparing(p -> String.valueOf(p.get("name")))).toList();
    }

    private Map<String, Object> petView(Map<String, Object> pet) {
        Map<String, Object> m = new LinkedHashMap<>(pet);
        Map<String, Object> owner = store.get("users", (String) pet.get("ownerId"));
        m.put("ownerName", owner == null ? "" : owner.get("fullName"));
        Period age = Period.between(LocalDate.parse((String) pet.get("birthDate")), LocalDate.now(clock));
        m.put("age", age.getYears() > 0 ? age.getYears() + " yr" : age.getMonths() + " mo");
        return m;
    }

    public Map<String, Object> savePet(Map<String, Object> user, String id, Map<String, Object> body) {
        Docs.allow(user, "OWNER", "ADMIN");
        Map<String, Object> pet;
        if (id == null) {
            pet = Docs.create();
            String ownerId = (String) user.get("id");
            if ("ADMIN".equals(user.get("role"))) {
                ownerId = String.valueOf(body.getOrDefault("ownerId", ""));
                Map<String, Object> owner = Docs.require(store, "users", ownerId, "Owner");
                if (!"OWNER".equals(owner.get("role"))) throw new ApiException(400, "Choose a pet owner.");
            }
            pet.put("ownerId", ownerId);
            pet.put("archived", false);
        } else {
            pet = ownedPet(user, id);
        }
        Input in = new Input(body);
        String name = in.text("name", 50);
        String species = in.oneOf("species", "Dog", "Cat", "Bird", "Rabbit", "Other");
        String breed = in.text("breed", 50);
        String sex = in.oneOf("sex", "Male", "Female");
        LocalDate birth = in.date("birthDate");
        if (birth != null && birth.isAfter(LocalDate.now(clock))) in.error("birthDate", "Birth date cannot be in the future.");
        in.check();
        pet.put("name", name);
        pet.put("species", species);
        pet.put("breed", breed);
        pet.put("sex", sex);
        pet.put("birthDate", birth.toString());
        store.put("pets", pet);
        return petView(pet);
    }

    /** Archiving keeps history but hides the pet from new bookings. */
    public void archivePet(Map<String, Object> user, String id) {
        Docs.allow(user, "OWNER", "ADMIN");
        Map<String, Object> pet = ownedPet(user, id);
        boolean booked = store.findBy("appointments", "petId", id).stream()
                .anyMatch(a -> "CONFIRMED".equals(a.get("status")) || "PENDING_PAYMENT".equals(a.get("status")));
        if (booked) throw new ApiException(409, "Cancel this pet's open appointments first.");
        pet.put("archived", true);
        store.put("pets", pet);
    }

    Map<String, Object> ownedPet(Map<String, Object> user, String id) {
        Map<String, Object> pet = Docs.require(store, "pets", id, "Pet");
        if ("OWNER".equals(user.get("role")) && !user.get("id").equals(pet.get("ownerId")))
            throw new ApiException(404, "Pet not found.");
        return pet;
    }

    // ---- services ----

    public List<Map<String, Object>> services() {
        return store.list("services").stream()
                .sorted(Comparator.comparing(s -> String.valueOf(s.get("name")))).toList();
    }

    public Map<String, Object> saveService(Map<String, Object> user, String id, Map<String, Object> body) {
        Docs.allow(user, "ADMIN");
        Map<String, Object> service = id == null ? Docs.create() : Docs.require(store, "services", id, "Service");
        Input in = new Input(body);
        String name = in.text("name", 60);
        String description = in.optional("description", 200);
        int duration = in.number("durationMinutes", 15, 240);
        int price = in.number("price", 0, 100000);
        int deposit = in.number("deposit", 0, 100000);
        if (deposit > price) in.error("deposit", "Deposit cannot be more than the price.");
        in.check();
        service.put("name", name);
        service.put("description", description);
        service.put("durationMinutes", duration);
        service.put("price", price);
        service.put("deposit", deposit);
        service.put("active", !Boolean.FALSE.equals(body.get("active")));
        store.put("services", service);
        return service;
    }

    // ---- veterinarians and hours ----

    public List<Map<String, Object>> vets() {
        return store.findBy("users", "role", "VET").stream()
                .filter(v -> Boolean.TRUE.equals(v.get("active")))
                .map(v -> Map.<String, Object>of("id", v.get("id"), "fullName", v.get("fullName"))).toList();
    }

    public List<Map<String, Object>> hours(String vetId) {
        return store.findBy("schedules", "vetId", vetId).stream()
                .sorted(Comparator.comparingInt(h -> DAYS.indexOf((String) h.get("day")))).toList();
    }

    /** Sets (or, when "off" is true, removes) one weekday of a vet's hours. */
    public List<Map<String, Object>> saveHours(Map<String, Object> user, String vetId, Map<String, Object> body) {
        Docs.allow(user, "VET", "ADMIN");
        if ("VET".equals(user.get("role")) && !user.get("id").equals(vetId))
            throw new ApiException(403, "You can only change your own hours.");
        Map<String, Object> vet = Docs.require(store, "users", vetId, "Veterinarian");
        if (!"VET".equals(vet.get("role"))) throw new ApiException(404, "Veterinarian not found.");
        Input in = new Input(body);
        String day = in.oneOf("day", DAYS.toArray(String[]::new));
        String id = vetId + "_" + day;
        if (Boolean.TRUE.equals(body.get("off"))) {
            in.check();
            store.delete("schedules", id);
            return hours(vetId);
        }
        LocalTime start = in.time("start");
        LocalTime end = in.time("end");
        if (start != null && end != null && !start.isBefore(end)) in.error("end", "End time must be after start time.");
        in.check();
        store.put("schedules", new LinkedHashMap<>(Map.of("id", id, "vetId", vetId, "day", day,
                "start", start.toString(), "end", end.toString())));
        return hours(vetId);
    }

    public void seedServices() {
        if (!store.list("services").isEmpty()) return;
        Map<String, Object> admin = Map.of("role", "ADMIN");
        saveService(admin, null, Map.of("name", "Consultation", "durationMinutes", 30, "price", 500, "deposit", 100));
        saveService(admin, null, Map.of("name", "Vaccination", "durationMinutes", 30, "price", 700, "deposit", 150));
        saveService(admin, null, Map.of("name", "Grooming", "durationMinutes", 60, "price", 600, "deposit", 100));
    }
}
