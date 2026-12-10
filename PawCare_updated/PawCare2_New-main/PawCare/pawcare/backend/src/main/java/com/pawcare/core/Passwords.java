package com.pawcare.core;

public interface Passwords {
    String hash(String raw);
    boolean matches(String raw, String hash);
}
