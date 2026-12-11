package com.example.demo.exception;

public class InvalidStateTransitionException extends RuntimeException {

    private final String currentState;
    private final String targetState;

    public InvalidStateTransitionException(String message) {
        this(message, null, null);
    }

    public InvalidStateTransitionException(String message, String currentState, String targetState) {
        super(message);
        this.currentState = currentState;
        this.targetState = targetState;
    }

    public String getCurrentState() {
        return currentState;
    }

    public String getTargetState() {
        return targetState;
    }
}
