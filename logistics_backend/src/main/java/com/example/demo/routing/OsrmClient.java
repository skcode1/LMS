package com.example.demo.routing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;

@Component
public class OsrmClient {

    private final OsrmProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public OsrmClient(OsrmProperties properties,
                      @Autowired(required = false) RestTemplateBuilder restTemplateBuilder,
                      ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        if (restTemplateBuilder != null) {
            this.restTemplate = restTemplateBuilder
                    .setConnectTimeout(java.time.Duration.ofMillis(properties.getConnectTimeoutMs()))
                    .setReadTimeout(java.time.Duration.ofMillis(properties.getReadTimeoutMs()))
                    .build();
        } else {
            this.restTemplate = new RestTemplate();
        }
    }

    @CircuitBreaker(name = "osrm", fallbackMethod = "getRouteFallback")
    public RouteResponse getRoute(double sourceLng, double sourceLat,
                                  double destLng, double destLat) {
        String url = UriComponentsBuilder.fromUriString(properties.getBaseUrl())
                .path("/route/v1/driving/{srcLng},{srcLat};{destLng},{destLat}")
                .queryParam("overview", "full")
                .queryParam("geometries", "geojson")
                .buildAndExpand(sourceLng, sourceLat, destLng, destLat)
                .toUriString();

        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        if (response.getStatusCode().isError() || response.getBody() == null) {
            throw new RoutingException("OSRM request failed: " + response.getStatusCode());
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(response.getBody());
        } catch (Exception e) {
            throw new RoutingException("OSRM response parse failed: " + e.getMessage());
        }
        if (!"Ok".equals(root.path("code").asText()) || root.path("routes").isEmpty()) {
            throw new RoutingException("OSRM returned no route");
        }

        JsonNode route = root.path("routes").get(0);
        JsonNode geometry = route.path("geometry").path("coordinates");
        List<double[]> coordinates = new ArrayList<>();
        for (JsonNode coord : geometry) {
            coordinates.add(new double[]{coord.get(0).asDouble(), coord.get(1).asDouble()});
        }

        double distanceMeters = route.path("distance").asDouble();
        double durationSeconds = route.path("duration").asDouble();

        return new RouteResponse(coordinates, distanceMeters / 1000.0, durationSeconds / 60.0);
    }

    public RouteResponse getRouteFallback(double sourceLng, double sourceLat,
                                          double destLng, double destLat, Throwable t) {
        // Straight-line fallback
        List<double[]> coordinates = new ArrayList<>();
        coordinates.add(new double[]{sourceLng, sourceLat});
        coordinates.add(new double[]{destLng, destLat});
        return new RouteResponse(coordinates, 0.0, 0.0);
    }

    public record RouteResponse(List<double[]> coordinates, double distanceKm, double durationMinutes) {}

    public static class RoutingException extends RuntimeException {
        public RoutingException(String message) {
            super(message);
        }
    }
}
