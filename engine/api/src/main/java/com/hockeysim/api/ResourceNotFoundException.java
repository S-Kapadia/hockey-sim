package com.hockeysim.api;

public final class ResourceNotFoundException extends RuntimeException {
    private final String code;

    public ResourceNotFoundException(String resource, long id) {
        super(resource.toLowerCase(java.util.Locale.ROOT) + " not found: " + id);
        this.code = resource + "_NOT_FOUND";
    }

    public String code() { return code; }
}
