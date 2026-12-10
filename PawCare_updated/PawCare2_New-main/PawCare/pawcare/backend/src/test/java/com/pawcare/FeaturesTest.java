package com.pawcare;

import com.pawcare.core.*;
import com.pawcare.service.*;
import com.pawcare.web.Router;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("unchecked")
class FeaturesTest {
    // Friday 2026-12-04, 09:00 in Manila
    private Instant now = Instant.parse("2026-12-04T01:00:00Z");
    private final Clock clock = new Clock() {
        public ZoneId getZone() { return ZoneId.of("Asia/Manila"); }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return now; }
    };
    private FakeSystems fake;
    private NotificationService notices;
    private PaymentService payments;
    private Router router;
    private Store store;
    private String admin, owner, other, vet, vetId, petId, serviceId;

    private Object call(String method, String path, String token, Map<String, Object> body) {
        return router.handle(method, path, Map.of(), body, token);
    }

    private Map<String, Object> obj(String method, String path, String token, Map<String, Object> body) {
        return (Map<String, Object>) call(method, path, token, body);
    }

    private int status(Runnable action) {
        return assertThrows(ApiException.class, action::run).status;
    }

    private static Map<String, Object> person(String email) {
        return new HashMap<>(Map.of("fullName", "Test " + email, "email", email, "mobile", "09171234567",
                "password", "Passw0rd1", "consent", true));
    }

    private String login(String email) {
        return (String) obj("POST", "auth/login", null, Map.of("email", email, "password", "Passw0rd1")).get("token");
    }

    private Map<String, Object> book(String date, String time) {
        return obj("POST", "appointments", owner,
                Map.of("petId", petId, "serviceId", serviceId, "vetId", vetId, "date", date, "time", time));
    }

    private Map<String, Object> shot(String title, String date, String due) {
        return Map.of("type", "VACCINATION", "title", title, "date", date, "nextDueDate", due);
    }

    private Map<String, Object> appointment(Object id) { return store.get("appointments", (String) id); }

    @BeforeEach
    void setUp() {
        store = new MemoryStore();
        fake = new FakeSystems(true);
        Passwords plain = new Passwords() {
            public String hash(String raw) { return "h:" + raw; }
            public boolean matches(String raw, String hash) { return hash.equals("h:" + raw); }
        };
        AccountService accounts = new AccountService(store, plain, new Tokens("x".repeat(32), clock), clock);
        ClinicService clinic = new ClinicService(store, clock);
        notices = new NotificationService(store, fake.sms, clock);
        payments = new PaymentService(store, fake.gateway, notices, clock, "http://app");
        AppointmentService appointments = new AppointmentService(store, clinic, clock, payments, notices);
        router = new Router(accounts, clinic, appointments, payments,
                new RecordService(store, clinic, fake.images, clock), new ReportService(store, appointments, clock));
        accounts.seedAdmin("admin@test.com", "Passw0rd1");
        clinic.seedServices();
        admin = login("admin@test.com");
        call("POST", "auth/register", null, person("owner@test.com"));
        call("POST", "auth/register", null, person("other@test.com"));
        owner = login("owner@test.com");
        other = login("other@test.com");
        Map<String, Object> v = person("vet@test.com");
        v.put("role", "VET");
        vetId = (String) obj("POST", "users", admin, v).get("id");
        vet = login("vet@test.com");
        for (String day : List.of("MONDAY", "FRIDAY"))
            call("PUT", "vets/" + vetId + "/hours", vet, Map.of("day", day, "start", "09:00", "end", "12:00"));
        petId = (String) obj("POST", "pets", owner, Map.of("name", "Bantay", "species", "Dog", "breed", "Aspin",
                "sex", "Male", "birthDate", "2023-01-15")).get("id");
        serviceId = ((List<Map<String, Object>>) call("GET", "services", owner, Map.of())).stream()
                .filter(s -> "Consultation".equals(s.get("name"))).findFirst().orElseThrow().get("id").toString();
    }

    @Test
    void depositConfirmsTheBookingOnlyAfterPayment() {
        Map<String, Object> made = book("2026-12-07", "09:00");
        String id = (String) made.get("id");
        assertEquals("PENDING_PAYMENT", made.get("status"));
        assertEquals("PENDING", made.get("paymentStatus"));
        assertEquals(409, status(() -> book("2026-12-07", "09:00"))); // slot is held
        assertEquals(404, status(() -> call("POST", "appointments/" + id + "/pay", other, Map.of())));
        call("POST", "appointments/" + id + "/pay", owner, Map.of());
        assertEquals("PENDING", obj("POST", "appointments/" + id + "/verify", owner, Map.of()).get("status"));
        assertEquals(401, status(() -> payments.webhook("bad", "{\"id\":\"cs_" + id + "\"}")));
        payments.webhook("good", "{\"id\":\"cs_" + id + "\"}"); // signed, but PayMongo says unpaid
        assertEquals("PENDING_PAYMENT", appointment(id).get("status"));
        fake.paid.add("cs_" + id);
        payments.webhook("good", "{\"id\":\"cs_" + id + "\"}");
        payments.webhook("good", "{\"id\":\"cs_" + id + "\"}");
        assertEquals("CONFIRMED", appointment(id).get("status"));
        assertEquals(1, fake.texts.size()); // one confirmation, even with a repeated webhook
        assertEquals(1, ((List<?>) call("GET", "payments", owner, Map.of())).size());
        assertEquals(0, ((List<?>) call("GET", "payments", other, Map.of())).size());
        assertEquals(403, status(() -> call("GET", "payments", vet, Map.of())));
        assertEquals(100L, obj("GET", "reports", admin, Map.of()).get("depositsToday"));
    }

    @Test
    void unpaidBookingExpiresAfterAnHour() {
        String id = (String) book("2026-12-07", "09:00").get("id");
        now = now.plus(Duration.ofMinutes(30));
        payments.expireUnpaid();
        assertEquals("PENDING_PAYMENT", appointment(id).get("status"));
        now = now.plus(Duration.ofMinutes(31));
        payments.expireUnpaid();
        assertEquals("CANCELLED", appointment(id).get("status"));
        assertEquals("VOID", store.get("payments", id).get("status"));
    }

    @Test
    void adminBookingNeedsNoDepositAndRemindsOnceWithin24Hours() {
        Map<String, Object> made = obj("POST", "appointments", admin,
                Map.of("petId", petId, "serviceId", serviceId, "vetId", vetId, "date", "2026-12-07", "time", "09:00"));
        assertEquals("CONFIRMED", made.get("status"));
        fake.texts.clear();
        notices.sendDueReminders();
        assertEquals(0, fake.texts.size()); // three days early
        now = Instant.parse("2026-12-06T01:00:00Z"); // exactly 24 hours before
        fake.smsFails = true;
        notices.sendDueReminders();
        fake.smsFails = false;
        notices.sendDueReminders();
        notices.sendDueReminders();
        assertEquals(1, fake.texts.size());
    }

    @Test
    void medicalRecordsAreRoleProtected() {
        String path = "pets/" + petId + "/records";
        assertEquals(403, status(() -> call("POST", path, owner, shot("Rabies", "2026-12-01", "2027-12-01"))));
        assertEquals(400, status(() -> call("POST", path, vet, shot("Rabies", "2026-12-01", "2026-11-01"))));
        String id = (String) obj("POST", path, vet, shot("Rabies", "2026-12-01", "2027-12-01")).get("id");
        assertEquals(1, ((List<?>) obj("GET", path, owner, Map.of()).get("records")).size());
        assertEquals(404, status(() -> call("GET", path, other, Map.of())));
        assertEquals(403, status(() -> call("DELETE", "records/" + id, vet, Map.of())));
        Map<String, Object> image = Map.of("image", "data:image/png;base64,AAAA");
        assertEquals("https://img.example/pawcare/cards", obj("POST", "records/" + id + "/card", vet, image).get("cardUrl"));
        assertEquals("https://img.example/pawcare/pets", obj("POST", "pets/" + petId + "/photo", owner, image).get("photoUrl"));
        assertEquals(400, status(() -> call("POST", "pets/" + petId + "/photo", owner, Map.of("image", "data:text/html;base64,AA"))));
        assertEquals(404, status(() -> call("POST", "pets/" + petId + "/photo", other, image)));
    }

    @Test
    void vaccinationRemindersUseTheLatestShot() {
        String path = "pets/" + petId + "/records";
        call("POST", path, vet, shot("Rabies", "2025-12-08", "2026-12-08"));
        assertEquals(1, ((List<?>) obj("GET", "reports", admin, Map.of()).get("upcomingVaccinations")).size());
        notices.sendDueReminders();
        notices.sendDueReminders();
        assertEquals(1, fake.texts.size());
        call("POST", path, vet, shot("rabies", "2026-12-04", "2027-12-04"));
        assertEquals(0, ((List<?>) obj("GET", "reports", admin, Map.of()).get("upcomingVaccinations")).size());
        assertEquals(403, status(() -> call("GET", "reports", vet, Map.of())));
    }
}
