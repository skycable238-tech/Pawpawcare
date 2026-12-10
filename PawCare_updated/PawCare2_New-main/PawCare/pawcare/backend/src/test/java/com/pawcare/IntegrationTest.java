package com.pawcare;

import com.pawcare.core.*;
import com.pawcare.integration.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class IntegrationTest {
    private final List<String> sent = new ArrayList<>();

    private Http replying(String body) {
        return (method, url, headers, content) -> {
            sent.add(method + " " + url + " " + content);
            return new Http.Response(200, body);
        };
    }

    @Test
    void semaphoreSendsFormFieldsAndRejectsErrors() {
        new Semaphore(replying("[{}]"), "key", "").send("09171234567", "Hi there");
        assertEquals("POST https://api.semaphore.co/api/v4/messages apikey=key&number=09171234567&message=Hi+there", sent.get(0));
        assertThrows(IllegalStateException.class, () -> new Semaphore(replying("{\"apikey\":[\"invalid\"]}"), "key", "").send("1", "x"));
    }

    @Test
    void cloudinarySignsTheUpload() {
        Json json = new Json() {
            public String write(Object v) { return ""; }
            public Map<String, Object> read(String t) { return Map.of("secure_url", "https://x"); }
        };
        Clock at = Clock.fixed(Instant.ofEpochSecond(1000), ZoneOffset.UTC);
        assertEquals("https://x", new Cloudinary(replying("{}"), json, at, "demo", "k", "abcd").upload("data:image/png;base64,AA", "f"));
        // SHA-1 of "folder=f&timestamp=1000abcd"
        assertTrue(sent.get(0).contains("signature=" + sha1("folder=f&timestamp=1000abcd")));
    }

    @Test
    void paymongoWebhookSignatureIsChecked() throws Exception {
        PayMongo pm = new PayMongo(replying("{}"), null, "sk_test_x", "whsk");
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("whsk".getBytes(), "HmacSHA256"));
        String sig = HexFormat.of().formatHex(mac.doFinal("123.{}".getBytes()));
        assertTrue(pm.validSignature("t=123,te=" + sig + ",li=", "{}"));
        assertFalse(pm.validSignature("t=123,te=" + sig + ",li=", "{ }"));
        assertFalse(pm.validSignature(null, "{}"));
    }

    private static String sha1(String text) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(text.getBytes()));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
