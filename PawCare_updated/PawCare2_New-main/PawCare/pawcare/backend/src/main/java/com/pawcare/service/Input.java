package com.pawcare.service;

import com.pawcare.core.ApiException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads request values and collects field-level errors. */
class Input {
    private final Map<String, Object> body;
    private final Map<String, String> errors = new LinkedHashMap<>();

    Input(Map<String, Object> body) { this.body = body; }

    String text(String field, int max) {
        Object v = body.get(field);
        String s = v == null ? "" : v.toString().trim();
        if (s.isEmpty()) errors.put(field, "This field is required.");
        else if (s.length() > max) errors.put(field, "Use at most " + max + " characters.");
        return s;
    }

    String optional(String field, int max) {
        Object v = body.get(field);
        String s = v == null ? "" : v.toString().trim();
        if (s.length() > max) errors.put(field, "Use at most " + max + " characters.");
        return s;
    }

    String email(String field) {
        String s = text(field, 120).toLowerCase();
        if (!s.isEmpty() && !s.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) errors.put(field, "Enter a valid email address.");
        return s;
    }

    String mobile(String field) {
        String s = text(field, 20);
        if (!s.isEmpty() && !s.matches("(09|\\+639)\\d{9}"))
            errors.put(field, "Use a Philippine mobile number, e.g. 09171234567.");
        return s;
    }

    String password(String field) {
        Object v = body.get(field);
        String s = v == null ? "" : v.toString();
        if (s.length() < 8 || s.length() > 72 || !s.matches(".*[A-Za-z].*") || !s.matches(".*\\d.*"))
            errors.put(field, "Use 8-72 characters with at least one letter and one number.");
        return s;
    }

    String oneOf(String field, String... allowed) {
        String s = text(field, 40);
        for (String a : allowed) if (a.equals(s)) return s;
        errors.put(field, "Choose one of: " + String.join(", ", allowed) + ".");
        return s;
    }

    LocalDate date(String field) {
        String s = text(field, 10);
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            errors.putIfAbsent(field, "Enter a valid date.");
            return null;
        }
    }

    LocalTime time(String field) {
        String s = text(field, 5);
        try {
            return LocalTime.parse(s);
        } catch (DateTimeParseException e) {
            errors.putIfAbsent(field, "Enter a valid time.");
            return null;
        }
    }

    int number(String field, int min, int max) {
        try {
            int n = Integer.parseInt(text(field, 9));
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException e) {
            // reported below
        }
        errors.put(field, "Enter a whole number from " + min + " to " + max + ".");
        return min;
    }

    void error(String field, String message) { errors.putIfAbsent(field, message); }

    void check() {
        if (!errors.isEmpty()) throw new ApiException(400, "Please correct the highlighted fields.", errors);
    }
}
