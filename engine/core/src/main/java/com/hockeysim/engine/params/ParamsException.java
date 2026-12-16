package com.hockeysim.engine.params;

public final class ParamsException extends RuntimeException {
    public ParamsException(String message) {
        super(message);
    }

    public ParamsException(String message, Throwable cause) {
        super(message, cause);
    }
}
