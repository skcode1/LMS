package com.example.demo.exception;

import org.springframework.dao.OptimisticLockingFailureException;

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
