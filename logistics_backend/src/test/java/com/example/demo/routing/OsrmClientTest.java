package com.example.demo.routing;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class OsrmClientTest {

    private OsrmProperties properties;
    private RestTemplate restTemplate;
    private OsrmClient client;

    @BeforeEach
    void setUp() {
        properties = new OsrmProperties();
        properties.setBaseUrl("https://osrm.example.test");
        properties.getRetry().setMaxAttempts(2);
        properties.getRetry().setBackoffMs(1L);
        properties.getFallback().setEnabled(true);
        properties.getFallback().setDetourFactor(1.3);
        properties.getFallback().setAverageSpeedKmh(50.0);

        restTemplate = mock(RestTemplate.class);
        client = new OsrmClient(properties, restTemplate, new ObjectMapper());
    }

    @Test
    void parsesLiveOsrmResponseWithOsrmSourceAndNoFallback() {
        String json = """
                {
                  "code": "Ok",
                  "routes": [{
                    "distance": 123456.0,
                    "duration": 7200.0,
                    "geometry": {
                      "coordinates": [[77.5946, 12.9716], [78.4867, 17.3850]]
                    }
                  }]
                }
                """;
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(json, HttpStatus.OK));

        OsrmClient.RouteResponse route = client.getRoute(77.5946, 12.9716, 78.4867, 17.3850);

        assertFalse(route.fallback());
        assertEquals("OSRM", route.routingSource());
        assertNull(route.warning());
        assertEquals(123.46, route.distanceKm());
        assertEquals(120.0, route.durationMinutes());
        assertEquals(2, route.coordinates().size());
    }

    @Test
    void retriesTransientFailureBeforeSucceeding() {
        String json = """
                {
                  "code": "Ok",
                  "routes": [{
                    "distance": 50000.0,
                    "duration": 3600.0,
                    "geometry": {
                      "coordinates": [[80.2707, 13.0827], [77.5946, 12.9716]]
                    }
                  }]
                }
                """;
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
                .thenThrow(new ResourceAccessException("Read timed out"))
                .thenReturn(new ResponseEntity<>(json, HttpStatus.OK));

        OsrmClient.RouteResponse route = client.getRoute(80.2707, 13.0827, 77.5946, 12.9716);

        assertFalse(route.fallback());
        assertEquals("OSRM", route.routingSource());
        assertEquals(50.0, route.distanceKm());
        verify(restTemplate, times(2)).getForEntity(anyString(), eq(String.class));
    }

    @Test
    void fallbackComputesRealisticHaversineDistanceAndDuration() {
        // Chennai (80.2707, 13.0827) -> Bengaluru (77.5946, 12.9716) (~290 km straight-line)
        OsrmClient.RouteResponse fallback = client.getRouteFallback(
                80.2707, 13.0827, 77.5946, 12.9716,
                new ResourceAccessException("Connection refused"));

        double rawKm = OsrmClient.calculateHaversineDistanceKm(List.of(
                new double[]{80.2707, 13.0827},
                new double[]{77.5946, 12.9716}
        ));
        double expectedKm = Math.round(rawKm * 1.3 * 100.0) / 100.0;
        double expectedMin = Math.max(1, (int) Math.round((expectedKm / 50.0) * 60.0));

        assertTrue(fallback.fallback());
        assertEquals("HAVERSINE_FALLBACK", fallback.routingSource());
        assertNotNull(fallback.warning());
        assertTrue(fallback.warning().contains("1.3x Haversine"));
        assertTrue(fallback.distanceKm() > 0.0);
        assertTrue(fallback.durationMinutes() > 0.0);
        assertEquals(expectedKm, fallback.distanceKm());
        assertEquals(expectedMin, fallback.durationMinutes());
        assertEquals(2, fallback.coordinates().size());
    }

    @Test
    void multiWaypointFallbackSumsSegmentDistances() {
        List<double[]> waypoints = List.of(
                new double[]{77.5946, 12.9716},
                new double[]{78.4867, 17.3850},
                new double[]{72.8777, 19.0760}
        );
        OsrmClient.RouteResponse fallback = client.buildFallbackRoute(waypoints, "OSRM 503");

        double rawKm = OsrmClient.calculateHaversineDistanceKm(waypoints);
        double expectedKm = Math.round(rawKm * 1.3 * 100.0) / 100.0;
        assertEquals(expectedKm, fallback.distanceKm());
        assertTrue(fallback.durationMinutes() > 0);
        assertEquals(3, fallback.coordinates().size());
    }

    @Test
    void identicalCoordinatesReturnZeroDistanceAndDurationInFallback() {
        OsrmClient.RouteResponse fallback = client.getRouteFallback(
                77.5946, 12.9716, 77.5946, 12.9716,
                new ResourceAccessException("Timeout"));

        assertTrue(fallback.fallback());
        assertEquals("HAVERSINE_FALLBACK", fallback.routingSource());
        assertEquals(0.0, fallback.distanceKm());
        assertEquals(0.0, fallback.durationMinutes());
    }

    @Test
    void strictModeThrowsServiceUnavailableWhenFallbackDisabled() {
        properties.getFallback().setEnabled(false);

        assertThrows(RoutingServiceUnavailableException.class, () ->
                client.getRouteFallback(80.2707, 13.0827, 77.5946, 12.9716,
                        new ResourceAccessException("Connection refused")));
    }
}
