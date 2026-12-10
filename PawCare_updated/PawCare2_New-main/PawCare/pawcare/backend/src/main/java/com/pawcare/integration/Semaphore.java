package com.pawcare.integration;

import com.pawcare.core.Http;
import com.pawcare.core.SmsSender;
import java.util.LinkedHashMap;
import java.util.Map;

public class Semaphore implements SmsSender {
    private final Http http;
    private final String apiKey;
    private final String senderName;

    public Semaphore(Http http, String apiKey, String senderName) {
        this.http = http;
        this.apiKey = apiKey;
        this.senderName = senderName;
    }

    @Override
    public boolean enabled() { return !apiKey.isBlank(); }

    @Override
    public void send(String number, String message) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("apikey", apiKey);
        fields.put("number", number);
        fields.put("message", message);
        if (!senderName.isBlank()) fields.put("sendername", senderName);
        Http.Response response = http.send("POST", "https://api.semaphore.co/api/v4/messages",
                Map.of("Content-Type", "application/x-www-form-urlencoded"), Encoding.form(fields));
        // A successful send returns a list of queued messages.
        if (!response.ok() || !response.body().trim().startsWith("["))
            throw new IllegalStateException("Semaphore " + response.status() + ": " + response.body());
    }
}
