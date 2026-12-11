package com.example.demo.security;

public class RevocationStoreUnavailableException extends RuntimeException {

    public RevocationStoreUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public RevocationStoreUnavailableException(String message) {
        super(message);
    }
}
