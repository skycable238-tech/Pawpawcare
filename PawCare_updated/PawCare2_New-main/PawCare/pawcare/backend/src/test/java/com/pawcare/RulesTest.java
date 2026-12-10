package com.pawcare;

import com.pawcare.core.*;
import com.pawcare.service.*;
import com.pawcare.web.Router;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("unchecked")
class RulesTest {
    // Friday 2026-12-04, 09:00 in Manila
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-04T01:00:00Z"), ZoneId.of("Asia/Manila"));
    private Router router;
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

    private Map<String, Object> booking(String date, String time) {
        return Map.of("petId", petId, "serviceId", serviceId, "vetId", vetId, "date", date, "time", time);
    }

    @BeforeEach
    void setUp() {
        Store store = new MemoryStore();
        Passwords plain = new Passwords() {
            public String hash(String raw) { return "h:" + raw; }
            public boolean matches(String raw, String hash) { return hash.equals("h:" + raw); }
        };
        AccountService accounts = new AccountService(store, plain, new Tokens("x".repeat(32), clock), clock);
        ClinicService clinic = new ClinicService(store, clock);
        FakeSystems off = new FakeSystems(false);
        NotificationService notices = new NotificationService(store, off.sms, clock);
        PaymentService payments = new PaymentService(store, off.gateway, notices, clock, "http://app");
        AppointmentService appointments = new AppointmentService(store, clinic, clock, payments, notices);
        router = new Router(accounts, clinic, appointments, payments,
                new RecordService(store, clinic, off.images, clock), new ReportService(store, appointments, clock));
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
    void accountRulesAreEnforced() {
        assertEquals(409, status(() -> call("POST", "auth/register", null, person("OWNER@test.com"))));
        assertEquals(400, status(() -> call("POST", "auth/register", null, Map.of())));
        assertEquals(401, status(() -> call("GET", "appointments", null, Map.of())));
        assertEquals(403, status(() -> call("GET", "users", owner, Map.of())));
        call("POST", "auth/logout", owner, Map.of());
        assertEquals(401, status(() -> call("GET", "profile", owner, Map.of())));
    }

    @Test
    void fiveWrongPasswordsLockTheAccount() {
        Map<String, Object> wrong = Map.of("email", "owner@test.com", "password", "nope");
        for (int i = 0; i < 5; i++) assertEquals(401, status(() -> call("POST", "auth/login", null, wrong)));
        assertEquals(429, status(() -> call("POST", "auth/login", null, wrong)));
    }

    @Test
    void bookingBlocksOverlapsAndBadSlots() {
        Map<String, Object> made = obj("POST", "appointments", owner, booking("2026-12-07", "09:00"));
        assertEquals("CONFIRMED", made.get("status"));
        assertEquals(409, status(() -> call("POST", "appointments", owner, booking("2026-12-07", "09:00"))));
        assertEquals(409, status(() -> call("POST", "appointments", owner, booking("2026-12-08", "09:00")))); // no hours
        assertEquals(409, status(() -> call("POST", "appointments", owner, booking("2026-11-30", "09:00")))); // past
        assertEquals(409, status(() -> call("POST", "appointments", owner, booking("2026-12-07", "12:00")))); // closed
        assertEquals(404, status(() -> call("POST", "appointments", other, booking("2026-12-07", "10:00")))); // not their pet
        assertEquals(403, status(() -> call("POST", "appointments", vet, booking("2026-12-07", "10:00"))));
    }

    @Test
    void eachRoleSeesOnlyWhatItShould() {
        call("POST", "appointments", owner, booking("2026-12-07", "09:00"));
        assertEquals(1, ((List<?>) call("GET", "appointments", owner, Map.of())).size());
        assertEquals(1, ((List<?>) call("GET", "appointments", vet, Map.of())).size());
        assertEquals(1, ((List<?>) call("GET", "appointments", admin, Map.of())).size());
        assertEquals(0, ((List<?>) call("GET", "appointments", other, Map.of())).size());
    }

    @Test
    void rescheduleCancelAndDelete() {
        String id = (String) obj("POST", "appointments", owner, booking("2026-12-07", "09:00")).get("id");
        Map<String, Object> moved = obj("PUT", "appointments/" + id, owner,
                Map.of("vetId", vetId, "date", "2026-12-07", "time", "10:00"));
        assertEquals("10:00", moved.get("time"));
        assertEquals(404, status(() -> call("POST", "appointments/" + id + "/cancel", other, Map.of())));
        assertEquals(409, status(() -> call("DELETE", "appointments/" + id, admin, Map.of())));
        assertEquals(409, status(() -> call("POST", "appointments/" + id + "/status", admin, Map.of("status", "COMPLETED"))));
        call("POST", "appointments/" + id + "/cancel", owner, Map.of());
        call("POST", "appointments", owner, booking("2026-12-07", "10:00")); // slot is free again
        call("DELETE", "appointments/" + id, admin, Map.of());
        assertEquals(1, ((List<?>) call("GET", "appointments", admin, Map.of())).size());
    }

    @Test
    void ownersNeed24HoursNoticeButAdminDoesNot() {
        String id = (String) obj("POST", "appointments", owner, booking("2026-12-04", "11:00")).get("id");
        assertEquals(409, status(() -> call("POST", "appointments/" + id + "/cancel", owner, Map.of())));
        assertEquals("CANCELLED", obj("POST", "appointments/" + id + "/cancel", admin, Map.of()).get("status"));
    }
}
