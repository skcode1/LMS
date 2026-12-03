package com.example.demo.routing;

/**
 * Thrown when live OSRM road routing fails and fallback routing is disabled.
 */
public class RoutingServiceUnavailableException extends RuntimeException {

    public RoutingServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
