package com.pawcare.core;

public interface SmsSender {
    boolean enabled();
    void send(String number, String message);
}
