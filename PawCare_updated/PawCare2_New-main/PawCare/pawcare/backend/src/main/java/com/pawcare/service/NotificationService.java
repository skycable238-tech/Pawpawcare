package com.pawcare.service;

import com.pawcare.core.SmsSender;
import com.pawcare.core.Store;
import java.time.*;
import java.util.*;

/** Booking confirmations, 24-hour appointment reminders and vaccination reminders by SMS. */
public class NotificationService {
    private static final int VACCINE_NOTICE_DAYS = 7;
    private static final System.Logger LOG = System.getLogger(NotificationService.class.getName());

    private final Store store;
    private final SmsSender sms;
    private final Clock clock;

    public NotificationService(Store store, SmsSender sms, Clock clock) {
        this.store = store;
        this.sms = sms;
        this.clock = clock;
    }

    void confirmed(Map<String, Object> a) {
        text(a.get("ownerId"), "PawCare: Your appointment for " + petName(a.get("petId")) + " is confirmed on "
                + a.get("date") + " at " + a.get("time") + ".");
    }

    /** Run often. Each reminder is sent once; a failed send is tried again on the next run. */
    public synchronized void sendDueReminders() {
        if (!sms.enabled()) return;
        LocalDateTime now = LocalDateTime.now(clock);
        for (Map<String, Object> a : store.findBy("appointments", "status", "CONFIRMED")) {
            String when = a.get("date") + " " + a.get("time");
            LocalDateTime start = LocalDate.parse((String) a.get("date")).atTime(LocalTime.parse((String) a.get("time")));
            if (when.equals(a.get("reminderFor")) || !start.isAfter(now) || start.isAfter(now.plusHours(24))) continue;
            if (text(a.get("ownerId"), "PawCare reminder: " + petName(a.get("petId")) + " has an appointment on "
                    + a.get("date") + " at " + a.get("time") + ".")) {
                a.put("reminderFor", when);
                store.put("appointments", a);
            }
        }

        LocalDate today = now.toLocalDate();
        for (Map<String, Object> v : RecordService.currentVaccinations(store)) {
            LocalDate due = LocalDate.parse((String) v.get("nextDueDate"));
            if (due.isBefore(today) || due.isAfter(today.plusDays(VACCINE_NOTICE_DAYS))) continue;
            if (due.toString().equals(v.get("remindedFor"))) continue;
            Map<String, Object> pet = store.get("pets", (String) v.get("petId"));
            if (pet == null || Boolean.TRUE.equals(pet.get("archived"))) continue;
            if (text(pet.get("ownerId"), "PawCare reminder: " + pet.get("name") + "'s " + v.get("title")
                    + " vaccination is due on " + due + ".")) {
                v.put("remindedFor", due.toString());
                store.put("records", v);
            }
        }
    }

    /** @return true when the message was handed to the SMS gateway. A failure never breaks the caller. */
    private boolean text(Object userId, String message) {
        if (!sms.enabled()) return false;
        Map<String, Object> user = store.get("users", (String) userId);
        if (user == null || !Boolean.TRUE.equals(user.get("active"))) return false;
        try {
            sms.send((String) user.get("mobile"), message);
            return true;
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "SMS not sent: " + e.getMessage());
            return false;
        }
    }

    private Object petName(Object petId) {
        Map<String, Object> pet = store.get("pets", (String) petId);
        return pet == null ? "your pet" : pet.get("name");
    }
}
