package com.pawcare.service;

import com.pawcare.core.*;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class AccountService {
    private static final int MAX_FAILURES = 5;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final Store store;
    private final Passwords passwords;
    private final Tokens tokens;
    private final Clock clock;
    private final Map<String, List<Instant>> failures = new ConcurrentHashMap<>();

    public AccountService(Store store, Passwords passwords, Tokens tokens, Clock clock) {
        this.store = store;
        this.passwords = passwords;
        this.tokens = tokens;
        this.clock = clock;
    }

    public static Map<String, Object> view(Map<String, Object> user) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : List.of("id", "fullName", "email", "mobile", "role", "active")) m.put(k, user.get(k));
        return m;
    }

    /** Public sign-up always creates a pet owner. */
    public Map<String, Object> register(Map<String, Object> body) {
        Input in = new Input(body);
        if (!Boolean.TRUE.equals(body.get("consent"))) in.error("consent", "You must accept the privacy notice.");
        return view(createUser(in, "OWNER"));
    }

    private Map<String, Object> createUser(Input in, String role) {
        String name = in.text("fullName", 100);
        String email = in.email("email");
        String mobile = in.mobile("mobile");
        String password = in.password("password");
        in.check();

        Map<String, Object> user = Docs.create();
        user.put("fullName", name);
        user.put("email", email);
        user.put("mobile", mobile);
        user.put("passwordHash", passwords.hash(password));
        user.put("role", role);
        user.put("active", true);
        user.put("tokenVersion", 0L);
        user.put("createdAt", clock.instant().toString());

        return store.transaction(tx -> {
            if (tx.get("userEmails", email) != null)
                throw new ApiException(409, "That email is already registered.",
                        Map.of("email", "That email is already registered."));
            tx.put("userEmails", new HashMap<>(Map.of("id", email, "userId", user.get("id"))));
            tx.put("users", user);
            return user;
        });
    }

    public Map<String, Object> login(Map<String, Object> body) {
        String email = String.valueOf(body.getOrDefault("email", "")).trim().toLowerCase();
        String password = String.valueOf(body.getOrDefault("password", ""));
        if (email.isEmpty() || password.isEmpty()) throw new ApiException(400, "Enter your email and password.");

        List<Instant> recent = failures.computeIfAbsent(email, k -> Collections.synchronizedList(new ArrayList<>()));
        recent.removeIf(t -> t.isBefore(clock.instant().minus(WINDOW)));
        if (recent.size() >= MAX_FAILURES)
            throw new ApiException(429, "Too many failed attempts. Try again in 15 minutes.");

        Map<String, Object> ref = email.contains("/") ? null : store.get("userEmails", email);
        Map<String, Object> user = ref == null ? null : store.get("users", (String) ref.get("userId"));
        if (user == null || !passwords.matches(password, (String) user.get("passwordHash"))) {
            recent.add(clock.instant());
            throw new ApiException(401, "Wrong email or password.");
        }
        if (!Boolean.TRUE.equals(user.get("active"))) throw new ApiException(403, "This account is deactivated.");
        failures.remove(email);
        String token = tokens.issue((String) user.get("id"), version(user));
        return Map.of("token", token, "user", view(user));
    }

    public Map<String, Object> authenticate(String token) {
        Tokens.Claims claims = tokens.verify(token);
        Map<String, Object> user = store.get("users", claims.userId());
        if (user == null || !Boolean.TRUE.equals(user.get("active")) || version(user) != claims.version())
            throw new ApiException(401, "Please log in.");
        return user;
    }

    public void logout(Map<String, Object> user) {
        user.put("tokenVersion", version(user) + 1);
        store.put("users", user);
    }

    public Map<String, Object> updateProfile(Map<String, Object> user, Map<String, Object> body) {
        Input in = new Input(body);
        String name = in.text("fullName", 100);
        String mobile = in.mobile("mobile");
        in.check();
        user.put("fullName", name);
        user.put("mobile", mobile);
        store.put("users", user);
        return view(user);
    }

    /** Ends every session, so the user logs in again with the new password. */
    public void changePassword(Map<String, Object> user, Map<String, Object> body) {
        Input in = new Input(body);
        String current = String.valueOf(body.getOrDefault("currentPassword", ""));
        String next = in.password("newPassword");
        if (!passwords.matches(current, (String) user.get("passwordHash")))
            in.error("currentPassword", "Current password is wrong.");
        in.check();
        user.put("passwordHash", passwords.hash(next));
        logout(user);
    }

    public List<Map<String, Object>> listUsers(Map<String, Object> actor) {
        Docs.allow(actor, "ADMIN");
        return store.list("users").stream()
                .sorted(Comparator.comparing(u -> String.valueOf(u.get("fullName"))))
                .map(AccountService::view).toList();
    }

    public Map<String, Object> adminCreate(Map<String, Object> actor, Map<String, Object> body) {
        Docs.allow(actor, "ADMIN");
        Input in = new Input(body);
        String role = in.oneOf("role", "OWNER", "VET", "ADMIN");
        return view(createUser(in, role));
    }

    public Map<String, Object> setActive(Map<String, Object> actor, String id, Map<String, Object> body) {
        Docs.allow(actor, "ADMIN");
        if (actor.get("id").equals(id)) throw new ApiException(400, "You cannot deactivate your own account.");
        Map<String, Object> user = Docs.require(store, "users", id, "User");
        user.put("active", Boolean.TRUE.equals(body.get("active")));
        store.put("users", user);
        return view(user);
    }

    public void seedAdmin(String email, String password) {
        if (email == null || email.isBlank() || store.get("userEmails", email.toLowerCase()) != null) return;
        createUser(new Input(Map.of("fullName", "Clinic Admin", "email", email, "mobile", "09170000000",
                "password", password)), "ADMIN");
    }

    private static long version(Map<String, Object> user) { return ((Number) user.get("tokenVersion")).longValue(); }
}
