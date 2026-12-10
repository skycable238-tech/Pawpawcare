package com.pawcare.core;

import java.util.Map;

public interface Json {
    String write(Object value);
    Map<String, Object> read(String text);
}
