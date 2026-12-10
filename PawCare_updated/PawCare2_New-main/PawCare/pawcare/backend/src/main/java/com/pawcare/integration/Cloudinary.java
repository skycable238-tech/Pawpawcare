package com.pawcare.integration;

import com.pawcare.core.*;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/** Signed upload from the server, so the API secret never reaches the browser. */
public class Cloudinary implements ImageStore {
    private final Http http;
    private final Json json;
    private final Clock clock;
    private final String cloud, key, secret;

    public Cloudinary(Http http, Json json, Clock clock, String cloud, String key, String secret) {
        this.http = http;
        this.json = json;
        this.clock = clock;
        this.cloud = cloud;
        this.key = key;
        this.secret = secret;
    }

    @Override
    public boolean enabled() { return !cloud.isBlank() && !key.isBlank() && !secret.isBlank(); }

    @Override
    public String upload(String dataUri, String folder) {
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("file", dataUri);
        fields.put("folder", folder);
        fields.put("timestamp", timestamp);
        fields.put("api_key", key);
        fields.put("signature", Encoding.sha1("folder=" + folder + "&timestamp=" + timestamp + secret));
        Http.Response response = http.send("POST", "https://api.cloudinary.com/v1_1/" + cloud + "/image/upload",
                Map.of("Content-Type", "application/x-www-form-urlencoded"), Encoding.form(fields));
        if (!response.ok()) throw new IllegalStateException("Cloudinary " + response.status() + ": " + response.body());
        return (String) json.read(response.body()).get("secure_url");
    }
}
