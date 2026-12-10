package com.pawcare.integration;

import com.pawcare.core.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** PayMongo Hosted Checkout: card data is entered on PayMongo's page and never reaches PawCare. */
public class PayMongo implements PaymentGateway {
    private static final String API = "https://api.paymongo.com";

    private final Http http;
    private final Json json;
    private final String secretKey;
    private final String webhookSecret;

    public PayMongo(Http http, Json json, String secretKey, String webhookSecret) {
        this.http = http;
        this.json = json;
        this.secretKey = secretKey;
        this.webhookSecret = webhookSecret;
    }

    @Override
    public boolean enabled() { return !secretKey.isBlank(); }

    @Override
    public Checkout create(String reference, String itemName, int pesos, String successUrl, String cancelUrl) {
        Map<String, Object> item = Map.of("name", itemName, "amount", pesos * 100, "currency", "PHP", "quantity", 1);
        Map<String, Object> attributes = Map.of("line_items", List.of(item),
                "payment_method_types", List.of("gcash", "paymaya", "card"),
                "reference_number", reference, "description", itemName,
                "success_url", successUrl, "cancel_url", cancelUrl);
        Map<?, ?> data = call("POST", "/v2/checkout_sessions", json.write(Map.of("data", Map.of("attributes", attributes))));
        Map<?, ?> values = attributesOf(data);
        return new Checkout((String) data.get("id"), (String) values.get("checkout_url"));
    }

    @Override
    public boolean isPaid(String sessionId) {
        Object payments = attributesOf(call("GET", "/v1/checkout_sessions/" + sessionId, null)).get("payments");
        if (!(payments instanceof List<?> list)) return false;
        return list.stream().anyMatch(p -> p instanceof Map<?, ?> m && "paid".equals(attributesOf(m).get("status")));
    }

    /** Header: t=timestamp,te=test signature,li=live signature. Signed text: timestamp.rawBody */
    @Override
    public boolean validSignature(String header, String rawBody) {
        if (webhookSecret.isBlank() || header == null) return false;
        Map<String, String> parts = new HashMap<>();
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2) parts.put(pair[0], pair[1]);
        }
        String given = parts.getOrDefault(secretKey.startsWith("sk_live") ? "li" : "te", "");
        String expected = Encoding.hmacSha256(webhookSecret, parts.get("t") + "." + rawBody);
        return MessageDigest.isEqual(expected.getBytes(), given.getBytes());
    }

    private static Map<?, ?> attributesOf(Map<?, ?> resource) {
        return resource.get("attributes") instanceof Map<?, ?> m ? m : resource;
    }

    private Map<?, ?> call(String method, String path, String body) {
        String auth = Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));
        Http.Response response = http.send(method, API + path,
                Map.of("Authorization", "Basic " + auth, "Content-Type", "application/json", "Accept", "application/json"), body);
        if (!response.ok()) throw new IllegalStateException("PayMongo " + response.status() + ": " + response.body());
        return (Map<?, ?>) json.read(response.body()).get("data");
    }
}
