package com.pawcare.core;

import java.util.Map;

/** Outbound HTTP, kept behind an interface so the external systems can be tested without a network. */
public interface Http {
    record Response(int status, String body) {
        public boolean ok() { return status >= 200 && status < 300; }
    }

    Response send(String method, String url, Map<String, String> headers, String body);
}
