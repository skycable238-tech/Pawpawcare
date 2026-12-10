package com.pawcare.service;

import com.pawcare.core.Store;
import java.time.*;
import java.util.*;

/** Admin dashboard: daily appointments, revenue and upcoming vaccinations. */
public class ReportService {
    private static final int VACCINE_WINDOW_DAYS = 30;

    private final Store store;
    private final AppointmentService appointments;
    private final Clock clock;

    public ReportService(Store store, AppointmentService appointments, Clock clock) {
        this.store = store;
        this.appointments = appointments;
        this.clock = clock;
    }

    public Map<String, Object> summary(Map<String, Object> user) {
        Docs.allow(user, "ADMIN");
        LocalDate today = LocalDate.now(clock);
        YearMonth month = YearMonth.from(today);

        List<Map<String, Object>> daily = appointments.list(user).stream()
                .filter(a -> today.toString().equals(a.get("date")) && !"CANCELLED".equals(a.get("status"))).toList();

        long depositsToday = 0, depositsMonth = 0;
        for (Map<String, Object> p : store.findBy("payments", "status", "PAID")) {
            LocalDate paid = Instant.parse((String) p.get("paidAt")).atZone(clock.getZone()).toLocalDate();
            long amount = ((Number) p.get("amount")).longValue();
            if (paid.equals(today)) depositsToday += amount;
            if (YearMonth.from(paid).equals(month)) depositsMonth += amount;
        }
        long completedMonth = store.findBy("appointments", "status", "COMPLETED").stream()
                .filter(a -> YearMonth.from(LocalDate.parse((String) a.get("date"))).equals(month))
                .mapToLong(a -> a.get("price") instanceof Number n ? n.longValue() : 0).sum();

        List<Map<String, Object>> due = new ArrayList<>();
        for (Map<String, Object> v : RecordService.currentVaccinations(store)) {
            LocalDate next = LocalDate.parse((String) v.get("nextDueDate"));
            if (next.isBefore(today) || next.isAfter(today.plusDays(VACCINE_WINDOW_DAYS))) continue;
            Map<String, Object> pet = store.get("pets", (String) v.get("petId"));
            if (pet == null || Boolean.TRUE.equals(pet.get("archived"))) continue;
            Map<String, Object> owner = store.get("users", (String) pet.get("ownerId"));
            due.add(Map.of("id", v.get("id"), "petId", pet.get("id"), "petName", pet.get("name"),
                    "vaccine", v.get("title"), "dueDate", next.toString(),
                    "ownerName", owner == null ? "" : owner.get("fullName")));
        }
        due.sort(Comparator.comparing(d -> (String) d.get("dueDate")));

        return Map.of("dailyAppointments", daily, "depositsToday", depositsToday, "depositsThisMonth", depositsMonth,
                "completedServicesThisMonth", completedMonth, "upcomingVaccinations", due);
    }
}
