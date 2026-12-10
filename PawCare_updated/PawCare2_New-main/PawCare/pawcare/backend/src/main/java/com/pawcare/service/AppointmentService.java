package com.pawcare.service;

import com.pawcare.core.*;
import java.time.*;
import java.util.*;

/** Core feature: appointment booking. */
public class AppointmentService {
    private static final int SLOT_STEP_MINUTES = 30;
    private static final int MAX_DAYS_AHEAD = 90;
    private static final Duration OWNER_NOTICE = Duration.ofHours(24);

    private final Store store;
    private final ClinicService clinic;
    private final Clock clock; // clinic time zone

    private final PaymentService payments;
    private final NotificationService notifications;

    public AppointmentService(Store store, ClinicService clinic, Clock clock,
                              PaymentService payments, NotificationService notifications) {
        this.payments = payments;
        this.notifications = notifications;
        this.store = store;
        this.clinic = clinic;
        this.clock = clock;
    }

    public List<String> slots(String vetId, String serviceId, String date, String ignoreId) {
        Input in = new Input(Map.of("date", date == null ? "" : date));
        LocalDate day = in.date("date");
        in.check();
        Map<String, Object> service = activeService(serviceId);
        requireVet(vetId);
        return freeSlots(store, vetId, minutes(service), day, ignoreId).stream().map(LocalTime::toString).toList();
    }

    private List<LocalTime> freeSlots(Store s, String vetId, int duration, LocalDate day, String ignoreId) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (day.isBefore(now.toLocalDate()) || day.isAfter(now.toLocalDate().plusDays(MAX_DAYS_AHEAD))) return List.of();
        Map<String, Object> hours = s.get("schedules", vetId + "_" + day.getDayOfWeek().name());
        if (hours == null) return List.of();
        List<Map<String, Object>> taken = s.findBy("appointments", "vetId", vetId).stream()
                .filter(a -> day.toString().equals(a.get("date")))
                .filter(a -> !"CANCELLED".equals(a.get("status")))
                .filter(a -> !a.get("id").equals(ignoreId))
                .toList();

        int open = LocalTime.parse((String) hours.get("start")).toSecondOfDay() / 60;
        int close = LocalTime.parse((String) hours.get("end")).toSecondOfDay() / 60;
        List<LocalTime> free = new ArrayList<>();
        for (int from = open; from + duration <= close; from += SLOT_STEP_MINUTES) {
            LocalTime time = LocalTime.ofSecondOfDay(from * 60L);
            if (!day.atTime(time).isAfter(now)) continue;
            int start = from;
            boolean overlaps = taken.stream().anyMatch(a -> {
                int aStart = LocalTime.parse((String) a.get("time")).toSecondOfDay() / 60;
                int aEnd = aStart + ((Number) a.get("durationMinutes")).intValue();
                return start < aEnd && aStart < start + duration;
            });
            if (!overlaps) free.add(time);
        }
        return free;
    }

    public List<Map<String, Object>> list(Map<String, Object> user) {
        String id = (String) user.get("id");
        List<Map<String, Object>> found = switch ((String) user.get("role")) {
            case "OWNER" -> store.findBy("appointments", "ownerId", id);
            case "VET" -> store.findBy("appointments", "vetId", id);
            default -> store.list("appointments");
        };
        return found.stream()
                .sorted(Comparator.comparing((Map<String, Object> a) -> a.get("date") + " " + a.get("time")))
                .map(this::view).toList();
    }

    private Map<String, Object> view(Map<String, Object> a) {
        Map<String, Object> m = new LinkedHashMap<>(a);
        m.put("petName", name("pets", a.get("petId"), "name"));
        m.put("ownerName", name("users", a.get("ownerId"), "fullName"));
        m.put("vetName", name("users", a.get("vetId"), "fullName"));
        m.put("serviceName", name("services", a.get("serviceId"), "name"));
        Map<String, Object> payment = store.get("payments", (String) a.get("id"));
        m.put("paymentStatus", payment == null ? "" : payment.get("status"));
        return m;
    }

    private Object name(String collection, Object id, String field) {
        Map<String, Object> doc = store.get(collection, (String) id);
        return doc == null ? "(removed)" : doc.get(field);
    }

    public Map<String, Object> book(Map<String, Object> user, Map<String, Object> body) {
        Docs.allow(user, "OWNER", "ADMIN");
        Input in = new Input(body);
        String petId = in.text("petId", 64);
        String serviceId = in.text("serviceId", 64);
        String vetId = in.text("vetId", 64);
        LocalDate date = in.date("date");
        LocalTime time = in.time("time");
        String reason = in.optional("reason", 300);
        in.check();

        Map<String, Object> pet = clinic.ownedPet(user, petId);
        if (Boolean.TRUE.equals(pet.get("archived"))) throw new ApiException(409, "This pet is archived.");
        Map<String, Object> service = activeService(serviceId);
        requireVet(vetId);

        Map<String, Object> a = Docs.create();
        a.put("petId", petId);
        a.put("ownerId", pet.get("ownerId"));
        a.put("serviceId", serviceId);
        a.put("durationMinutes", minutes(service));
        a.put("reason", reason);
        int deposit = amount(service, "deposit");
        boolean payFirst = payments.depositRequired(user, deposit);
        a.put("price", amount(service, "price"));
        a.put("status", payFirst ? "PENDING_PAYMENT" : "CONFIRMED");
        a.put("createdBy", user.get("id"));
        a.put("createdAt", clock.instant().toString());
        place(a, vetId, date, time);
        if (payFirst) payments.open(a, deposit);
        else notifications.confirmed(a);
        return view(a);
    }

    /** Checks the slot and saves inside one transaction so two bookings cannot overlap. */
    private Map<String, Object> place(Map<String, Object> a, String vetId, LocalDate date, LocalTime time) {
        return store.transaction(tx -> {
            String lockId = vetId + "_" + date;
            Map<String, Object> lock = tx.get("vetDays", lockId);
            long revision = lock == null ? 0 : ((Number) lock.get("revision")).longValue();
            int duration = ((Number) a.get("durationMinutes")).intValue();
            if (!freeSlots(tx, vetId, duration, date, (String) a.get("id")).contains(time))
                throw new ApiException(409, "That time slot is not available. Please choose another.",
                        Map.of("time", "Not available."));
            a.put("vetId", vetId);
            a.put("date", date.toString());
            a.put("time", time.toString());
            a.put("updatedAt", clock.instant().toString());
            tx.put("vetDays", new HashMap<>(Map.of("id", lockId, "revision", revision + 1)));
            tx.put("appointments", a);
            return a;
        });
    }

    public Map<String, Object> reschedule(Map<String, Object> user, String id, Map<String, Object> body) {
        Map<String, Object> a = changeable(user, id);
        Input in = new Input(body);
        String vetId = in.text("vetId", 64);
        LocalDate date = in.date("date");
        LocalTime time = in.time("time");
        String reason = in.optional("reason", 300);
        in.check();
        requireVet(vetId);
        a.put("reason", reason);
        return view(place(a, vetId, date, time));
    }

    public Map<String, Object> cancel(Map<String, Object> user, String id) {
        Map<String, Object> a = changeable(user, id);
        payments.voidUnpaid(id);
        return setStatus(a, "CANCELLED");
    }

    public Map<String, Object> mark(Map<String, Object> user, String id, Map<String, Object> body) {
        Docs.allow(user, "ADMIN");
        Input in = new Input(body);
        String status = in.oneOf("status", "COMPLETED", "NO_SHOW");
        in.check();
        Map<String, Object> a = Docs.require(store, "appointments", id, "Appointment");
        if (!"CONFIRMED".equals(a.get("status"))) throw new ApiException(409, "Only confirmed appointments can be changed.");
        if (startOf(a).isAfter(LocalDateTime.now(clock)))
            throw new ApiException(409, "This appointment has not started yet.");
        return setStatus(a, status);
    }

    public void delete(Map<String, Object> user, String id) {
        Docs.allow(user, "ADMIN");
        Map<String, Object> a = Docs.require(store, "appointments", id, "Appointment");
        if (!"CANCELLED".equals(a.get("status")))
            throw new ApiException(409, "Only cancelled appointments can be deleted.");
        store.delete("appointments", id);
    }

    private Map<String, Object> changeable(Map<String, Object> user, String id) {
        Docs.allow(user, "OWNER", "ADMIN");
        Map<String, Object> a = Docs.require(store, "appointments", id, "Appointment");
        boolean owner = "OWNER".equals(user.get("role"));
        if (owner && !user.get("id").equals(a.get("ownerId"))) throw new ApiException(404, "Appointment not found.");
        boolean unpaid = "PENDING_PAYMENT".equals(a.get("status"));
        if (!unpaid && !"CONFIRMED".equals(a.get("status")))
            throw new ApiException(409, "Only confirmed or unpaid appointments can be changed.");
        if (owner && !unpaid && startOf(a).isBefore(LocalDateTime.now(clock).plus(OWNER_NOTICE)))
            throw new ApiException(409, "Changes are allowed only 24 hours or more before the appointment. Please call the clinic.");
        return a;
    }

    private Map<String, Object> setStatus(Map<String, Object> a, String status) {
        a.put("status", status);
        a.put("updatedAt", clock.instant().toString());
        store.put("appointments", a);
        return view(a);
    }

    private static int amount(Map<String, Object> service, String field) {
        return ((Number) service.get(field)).intValue();
    }

    private static LocalDateTime startOf(Map<String, Object> a) {
        return LocalDate.parse((String) a.get("date")).atTime(LocalTime.parse((String) a.get("time")));
    }

    private static int minutes(Map<String, Object> service) {
        return ((Number) service.get("durationMinutes")).intValue();
    }

    private Map<String, Object> activeService(String id) {
        Map<String, Object> s = Docs.require(store, "services", id, "Service");
        if (!Boolean.TRUE.equals(s.get("active"))) throw new ApiException(409, "That service is not offered now.");
        return s;
    }

    private void requireVet(String id) {
        Map<String, Object> v = Docs.require(store, "users", id, "Veterinarian");
        if (!"VET".equals(v.get("role")) || !Boolean.TRUE.equals(v.get("active")))
            throw new ApiException(404, "Veterinarian not found.");
    }
}
