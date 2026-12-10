package com.pawcare;

import com.pawcare.core.*;
import java.util.*;

/** Stand-ins for PayMongo, Semaphore and Cloudinary. */
class FakeSystems {
    final List<String> texts = new ArrayList<>();
    final Set<String> paid = new HashSet<>();
    boolean smsFails;
    final PaymentGateway gateway;
    final SmsSender sms;
    final ImageStore images;

    FakeSystems(boolean enabled) {
        gateway = new PaymentGateway() {
            public boolean enabled() { return enabled; }
            public Checkout create(String ref, String name, int pesos, String ok, String cancel) {
                return new Checkout("cs_" + ref, "https://checkout.example/" + ref);
            }
            public boolean isPaid(String session) { return paid.contains(session); }
            public boolean validSignature(String header, String body) { return "good".equals(header); }
        };
        sms = new SmsSender() {
            public boolean enabled() { return enabled; }
            public void send(String number, String message) {
                if (smsFails) throw new IllegalStateException("down");
                texts.add(message);
            }
        };
        images = new ImageStore() {
            public boolean enabled() { return enabled; }
            public String upload(String data, String folder) { return "https://img.example/" + folder; }
        };
    }
}
