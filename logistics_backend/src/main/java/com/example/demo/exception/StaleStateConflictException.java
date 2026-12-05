package com.example.demo.exception;

import org.springframework.dao.OptimisticLockingFailureException;

/**
 * Thrown when an update supplies an expected entity version that no longer matches
 * the persisted database version, signalling a stale concurrent edit.
 */
public class StaleStateConflictException extends OptimisticLockingFailureException {

    private final Long currentVersion;

    public StaleStateConflictException(String message, Long currentVersion) {
        super(message);
        this.currentVersion = currentVersion;
    }

    public Long getCurrentVersion() {
        return currentVersion;
    }
}
