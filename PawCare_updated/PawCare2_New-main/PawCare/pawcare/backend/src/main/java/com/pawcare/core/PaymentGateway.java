package com.pawcare.core;

public interface PaymentGateway {
    record Checkout(String sessionId, String url) {}

    boolean enabled();
    Checkout create(String reference, String itemName, int pesos, String successUrl, String cancelUrl);
    boolean isPaid(String sessionId);
    boolean validSignature(String header, String rawBody);
}
