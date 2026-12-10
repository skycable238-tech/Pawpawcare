package com.pawcare.service;

import com.pawcare.core.*;
import java.time.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Online deposits. One payment record per appointment, stored under the appointment's id. */
public class PaymentService {
    private static final Duration HOLD = Duration.ofMinutes(60);
    private static final Pattern SESSION = Pattern.compile("cs_[A-Za-z0-9]+");

    private final Store store;
    private final PaymentGateway gateway;
    private final NotificationService notifications;
    private final Clock clock;
    private final String appUrl;

    public PaymentService(Store store, PaymentGateway gateway, NotificationService notifications, Clock clock, String appUrl) {
        this.store = store;
        this.gateway = gateway;
        this.notifications = notifications;
        this.clock = clock;
        this.appUrl = appUrl;
    }

    boolean depositRequired(Map<String, Object> user, int deposit) {
        return gateway.enabled() && deposit > 0 && "OWNER".equals(user.get("role"));
    }

    void open(Map<String, Object> appointment, int deposit) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", appointment.get("id"));
        p.put("ownerId", appointment.get("ownerId"));
        p.put("amount", deposit);
        p.put("status", "PENDING");
        p.put("createdAt", clock.instant().toString());
        store.put("payments", p);
    }

    /** Returns the PayMongo page where the deposit is paid, creating it on first use. */
    public Map<String, Object> checkout(Map<String, Object> user, String appointmentId) {
        Map<String, Object> p = visible(user, appointmentId);
        Map<String, Object> a = Docs.require(store, "appointments", appointmentId, "Appointment");
        if (!"PENDING_PAYMENT".equals(a.get("status")) || !"PENDING".equals(p.get("status")))
            throw new ApiException(409, "No deposit is waiting for this appointment.");
        if (p.get("checkoutUrl") == null) {
            PaymentGateway.Checkout checkout;
            try {
                checkout = gateway.create(appointmentId, "PawCare appointment deposit", ((Number) p.get("amount")).intValue(),
                        appUrl + "/appointments?paid=" + appointmentId, appUrl + "/appointments");
            } catch (IllegalStateException e) {
                System.getLogger(PaymentService.class.getName()).log(System.Logger.Level.ERROR, e.getMessage());
                throw new ApiException(502, "The payment page could not be opened. Please try again.");
            }
            p.put("sessionId", checkout.sessionId());
            p.put("checkoutUrl", checkout.url());
            store.put("payments", p);
        }
        return Map.of("checkoutUrl", p.get("checkoutUrl"));
    }

    /** Asks PayMongo directly. Used when the owner returns, and works even without a webhook. */
    public Map<String, Object> verify(Map<String, Object> user, String appointmentId) {
        Map<String, Object> p = visible(user, appointmentId);
        confirmIfPaid(p);
        return Map.of("status", store.get("payments", appointmentId).get("status"));
    }

    /** The body is only used to find the session; PayMongo is then asked whether it was really paid. */
    public void webhook(String signature, String rawBody) {
        if (!gateway.validSignature(signature, rawBody)) throw new ApiException(401, "Invalid signature.");
        Matcher m = SESSION.matcher(rawBody);
        Set<String> seen = new HashSet<>();
        while (m.find()) {
            if (seen.add(m.group())) store.findBy("payments", "sessionId", m.group()).forEach(this::confirmIfPaid);
        }
    }

    public List<Map<String, Object>> list(Map<String, Object> user) {
        Docs.allow(user, "OWNER", "ADMIN");
        List<Map<String, Object>> found = "OWNER".equals(user.get("role"))
                ? store.findBy("payments", "ownerId", user.get("id")) : store.list("payments");
        return found.stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>(p);
            m.remove("sessionId");
            m.remove("checkoutUrl");
            Map<String, Object> a = store.get("appointments", (String) p.get("id"));
            Map<String, Object> owner = store.get("users", (String) p.get("ownerId"));
            Map<String, Object> pet = a == null ? null : store.get("pets", (String) a.get("petId"));
            m.put("ownerName", owner == null ? "(removed)" : owner.get("fullName"));
            m.put("petName", pet == null ? "(removed)" : pet.get("name"));
            m.put("appointmentDate", a == null ? "" : a.get("date"));
            m.put("appointmentStatus", a == null ? "DELETED" : a.get("status"));
            return m;
        }).sorted(Comparator.comparing((Map<String, Object> p) -> (String) p.get("createdAt")).reversed()).toList();
    }

    /** Frees the slot of a booking whose deposit was not paid in time. */
    public void expireUnpaid() {
        for (Map<String, Object> a : store.findBy("appointments", "status", "PENDING_PAYMENT")) {
            Map<String, Object> p = store.get("payments", (String) a.get("id"));
            if (p == null || Instant.parse((String) p.get("createdAt")).plus(HOLD).isAfter(clock.instant())) continue;
            try {
                confirmIfPaid(p);
            } catch (RuntimeException e) {
                continue; // PayMongo could not be reached; try again later
            }
            Map<String, Object> latest = store.get("appointments", (String) a.get("id"));
            if (!"PENDING_PAYMENT".equals(latest.get("status"))) continue;
            latest.put("status", "CANCELLED");
            latest.put("updatedAt", clock.instant().toString());
            store.put("appointments", latest);
            voidUnpaid((String) a.get("id"));
        }
    }

    void voidUnpaid(String appointmentId) {
        Map<String, Object> p = store.get("payments", appointmentId);
        if (p != null && "PENDING".equals(p.get("status"))) {
            p.put("status", "VOID");
            store.put("payments", p);
        }
    }

    /** Safe to call repeatedly. Money that arrives after a cancellation is still recorded, for refunding. */
    private void confirmIfPaid(Map<String, Object> payment) {
        String id = (String) payment.get("id");
        String session = (String) payment.get("sessionId");
        if (session == null || "PAID".equals(payment.get("status")) || !gateway.isPaid(session)) return;
        Map<String, Object> confirmed = store.transaction(tx -> {
            Map<String, Object> p = tx.get("payments", id);
            Map<String, Object> a = tx.get("appointments", id);
            if ("PAID".equals(p.get("status"))) return null;
            p.put("status", "PAID");
            p.put("paidAt", clock.instant().toString());
            tx.put("payments", p);
            if (a == null || !"PENDING_PAYMENT".equals(a.get("status"))) return null;
            a.put("status", "CONFIRMED");
            a.put("updatedAt", clock.instant().toString());
            tx.put("appointments", a);
            return a;
        });
        if (confirmed != null) notifications.confirmed(confirmed);
    }

    private Map<String, Object> visible(Map<String, Object> user, String appointmentId) {
        Docs.allow(user, "OWNER", "ADMIN");
        Map<String, Object> p = Docs.require(store, "payments", appointmentId, "Payment");
        if ("OWNER".equals(user.get("role")) && !user.get("id").equals(p.get("ownerId")))
            throw new ApiException(404, "Payment not found.");
        return p;
    }
}
