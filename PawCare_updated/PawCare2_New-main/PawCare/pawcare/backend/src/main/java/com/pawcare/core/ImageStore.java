package com.pawcare.core;

public interface ImageStore {
    boolean enabled();
    /** @param dataUri a base64 image. @return the public https URL of the stored file */
    String upload(String dataUri, String folder);
}
