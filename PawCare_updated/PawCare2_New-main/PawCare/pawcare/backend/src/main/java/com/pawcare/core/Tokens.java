package com.pawcare.core;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** HMAC-signed session token: userId.version.expiry.signature */
public class Tokens {
    public record Claims(String userId, long version) {}

    private static final long LIFETIME_SECONDS = 3600;
    private final byte[] secret;
    private final Clock clock;

    public Tokens(String secret, Clock clock) {
        if (secret == null || secret.length() < 32)
            throw new IllegalStateException("TOKEN_SECRET must be at least 32 characters");
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    public String issue(String userId, long version) {
        String body = userId + "." + version + "." + (clock.instant().getEpochSecond() + LIFETIME_SECONDS);
        return body + "." + sign(body);
    }

    public Claims verify(String token) {
        if (token == null) throw expired();
        int cut = token.lastIndexOf('.');
        if (cut < 0) throw expired();
        String body = token.substring(0, cut);
        if (!MessageDigest.isEqual(sign(body).getBytes(), token.substring(cut + 1).getBytes())) throw expired();
        String[] parts = body.split("\\.");
        if (parts.length != 3 || Long.parseLong(parts[2]) < clock.instant().getEpochSecond()) throw expired();
        return new Claims(parts[0], Long.parseLong(parts[1]));
    }

    private static ApiException expired() { return new ApiException(401, "Please log in."); }

    private String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
