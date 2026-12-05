package com.example.demo.routing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Component
public class OsrmClient {

    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double METERS_PER_KILOMETER = 1000.0;
    private static final int SECONDS_PER_MINUTE = 60;
    private static final String SOURCE_OSRM = "OSRM";
    private static final String SOURCE_FALLBACK = "HAVERSINE_FALLBACK";

    private final OsrmProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;
    private final ObservationRegistry observationRegistry;
    private DynamicSpeedResolver dynamicSpeedResolver;

    @Autowired
    public OsrmClient(OsrmProperties properties,
                      @Nullable RestTemplateBuilder restTemplateBuilder,
                      ObjectMapper objectMapper,
                      ObjectProvider<MeterRegistry> meterRegistryProvider,
                      ObjectProvider<ObservationRegistry> observationRegistryProvider) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.meterRegistry = meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null;
        this.observationRegistry = observationRegistryProvider != null
                ? observationRegistryProvider.getIfAvailable()
                : ObservationRegistry.NOOP;
        if (restTemplateBuilder != null) {
            this.restTemplate = restTemplateBuilder
                    .setConnectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()))
                    .setReadTimeout(Duration.ofMillis(properties.getReadTimeoutMs()))
                    .build();
        } else {
            this.restTemplate = new RestTemplate();
        }
    }

    OsrmClient(OsrmProperties properties, RestTemplate restTemplate, ObjectMapper objectMapper) {
        this(properties, restTemplate, objectMapper, null, null);
    }

    OsrmClient(OsrmProperties properties,
               RestTemplate restTemplate,
               ObjectMapper objectMapper,
               @Nullable MeterRegistry meterRegistry,
               @Nullable ObservationRegistry observationRegistry) {
        this.properties = properties;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.meterRegistry = meterRegistry;
        this.observationRegistry = observationRegistry != null ? observationRegistry : ObservationRegistry.NOOP;
    }

    @Autowired(required = false)
    public void setDynamicSpeedResolver(DynamicSpeedResolver dynamicSpeedResolver) {
        this.dynamicSpeedResolver = dynamicSpeedResolver;
    }

    @CircuitBreaker(name = "osrm", fallbackMethod = "getRouteFallback")
    public RouteResponse getRoute(double sourceLng, double sourceLat,
                                  double destLng, double destLat) {
        ObservationRegistry registry = observationRegistry != null ? observationRegistry : ObservationRegistry.NOOP;
        return Observation.createNotStarted("osrm.route", registry)
                .lowCardinalityKeyValue("fallback.enabled", String.valueOf(properties.getFallback().isEnabled()))
                .observe(() -> fetchLiveOsrmRoute(sourceLng, sourceLat, destLng, destLat));
    }

    private RouteResponse fetchLiveOsrmRoute(double sourceLng, double sourceLat,
                                             double destLng, double destLat) {
        String configuredBaseUrl = properties.getBaseUrl();
        if (configuredBaseUrl == null || configuredBaseUrl.isBlank()) {
            throw new RoutingException("OSRM base URL is not configured");
        }
        String url = UriComponentsBuilder.fromUriString(configuredBaseUrl.trim())
                .path("/route/v1/driving/{srcLng},{srcLat};{destLng},{destLat}")
                .queryParam("overview", "full")
                .queryParam("geometries", "geojson")
                .buildAndExpand(sourceLng, sourceLat, destLng, destLat)
                .toUriString();

        ResponseEntity<String> response = executeWithRetries(url);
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

        double distanceKm = roundTwoDecimals(route.path("distance").asDouble() / METERS_PER_KILOMETER);
        double durationMinutes = roundTwoDecimals(route.path("duration").asDouble() / SECONDS_PER_MINUTE);

        recordOutcome("osrm");
        return new RouteResponse(coordinates, distanceKm, durationMinutes, false, SOURCE_OSRM, null);
    }

    private ResponseEntity<String> executeWithRetries(String url) {
        int maxAttempts = Math.max(1, properties.getRetry().getMaxAttempts());
        long backoffMs = Math.max(0L, properties.getRetry().getBackoffMs());

        RuntimeException lastException = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return restTemplate.getForEntity(url, String.class);
            } catch (HttpClientErrorException ex) {
                throw new RoutingException("OSRM client error: " + ex.getStatusCode());
            } catch (ResourceAccessException | HttpServerErrorException ex) {
                lastException = ex;
                if (attempt < maxAttempts) {
                    log.debug("OSRM request attempt {}/{} failed ({}); retrying in {}ms",
                            attempt, maxAttempts, ex.getMessage(), backoffMs);
                    sleepBackoff(backoffMs);
                }
            }
        }
        throw lastException != null ? lastException : new RoutingException("OSRM request failed");
    }

    private void sleepBackoff(long backoffMs) {
        if (backoffMs <= 0L) {
            return;
        }
        try {
            Thread.sleep(backoffMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RoutingException("Interrupted during OSRM retry backoff");
        }
    }

    public RouteResponse getRouteFallback(double sourceLng, double sourceLat,
                                          double destLng, double destLat, Throwable t) {
        String reason = t != null && t.getMessage() != null && !t.getMessage().isBlank()
                ? t.getMessage()
                : (t != null ? t.getClass().getSimpleName() : "OSRM unavailable");

        if (!properties.getFallback().isEnabled()) {
            recordOutcome("error");
            log.warn("OSRM routing failed for ({},{}) -> ({},{}) with fallback disabled; reason='{}'",
                    sourceLat, sourceLng, destLat, destLng, reason);
            throw new RoutingServiceUnavailableException(
                    "Live OSRM routing is unavailable and fallback is disabled", t);
        }

        List<double[]> waypoints = List.of(
                new double[]{sourceLng, sourceLat},
                new double[]{destLng, destLat}
        );
        return buildFallbackRoute(waypoints, reason);
    }

    /**
     * Computes a realistic fallback route across one or more [lng, lat] waypoints using
     * segment-wise Haversine distance multiplied by the configured road detour factor.
     */
    public RouteResponse buildFallbackRoute(List<double[]> waypoints, String reason) {
        double rawHaversineKm = calculateHaversineDistanceKm(waypoints);
        double detourFactor = properties.getFallback().getDetourFactor();
        Double configuredSpeed = properties.getFallback().getAverageSpeedKmh();

        double estimatedDistanceKm;
        double durationMinutes;
        if (rawHaversineKm <= 0.0) {
            estimatedDistanceKm = 0.0;
            durationMinutes = 0.0;
        } else {
            estimatedDistanceKm = roundTwoDecimals(rawHaversineKm * detourFactor);
            double effectiveSpeed;
            if (configuredSpeed != null && configuredSpeed > 0.0) {
                effectiveSpeed = configuredSpeed;
            } else if (dynamicSpeedResolver != null) {
                effectiveSpeed = dynamicSpeedResolver.resolveFallbackSpeedKmh();
            } else {
                throw new IllegalStateException(
                        "Routing fallback speed must be configured via app.routing.speed.default-fallback-kmh");
            }
            durationMinutes = Math.max(1, (int) Math.round((estimatedDistanceKm / effectiveSpeed) * SECONDS_PER_MINUTE));
        }

        String warning = "OSRM service unavailable; using estimated road distance (%.1fx Haversine)"
                .formatted(detourFactor);

        double[] first = waypoints.get(0);
        double[] last = waypoints.get(waypoints.size() - 1);
        recordOutcome("fallback");
        log.warn("OSRM routing degraded for ({},{}) -> ({},{}); reason='{}'; fallback distanceKm={}, durationMinutes={}",
                first[1], first[0], last[1], last[0], reason, estimatedDistanceKm, durationMinutes);

        return new RouteResponse(
                new ArrayList<>(waypoints),
                estimatedDistanceKm,
                durationMinutes,
                true,
                SOURCE_FALLBACK,
                warning
        );
    }

    private void recordOutcome(String outcome) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("osrm.requests.total")
                .description("Total OSRM routing requests partitioned by outcome")
                .tag("outcome", outcome)
                .register(meterRegistry)
                .increment();
    }

    static double calculateHaversineDistanceKm(List<double[]> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            return 0.0;
        }
        double totalKm = 0.0;
        for (int i = 1; i < waypoints.size(); i++) {
            double[] prev = waypoints.get(i - 1);
            double[] curr = waypoints.get(i);
            totalKm += haversineSegmentKm(prev[1], prev[0], curr[1], curr[0]);
        }
        return totalKm;
    }

    private static double haversineSegmentKm(double lat1, double lon1, double lat2, double lon2) {
        if (Double.compare(lat1, lat2) == 0 && Double.compare(lon1, lon2) == 0) {
            return 0.0;
        }
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2.0) * Math.sin(dLat / 2.0)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2.0) * Math.sin(dLon / 2.0);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
        return EARTH_RADIUS_KM * c;
    }

    private static double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public record RouteResponse(
            List<double[]> coordinates,
            double distanceKm,
            double durationMinutes,
            boolean fallback,
            String routingSource,
            String warning
    ) {
        public RouteResponse(List<double[]> coordinates, double distanceKm, double durationMinutes) {
            this(coordinates, distanceKm, durationMinutes, false, SOURCE_OSRM, null);
        }
    }

    public static class RoutingException extends RuntimeException {
        public RoutingException(String message) {
            super(message);
        }
    }
}
