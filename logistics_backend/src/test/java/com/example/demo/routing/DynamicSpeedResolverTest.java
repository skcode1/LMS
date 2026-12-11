package com.example.demo.routing;

import com.example.demo.entity.Shipment;
import com.example.demo.entity.TelemetryEvent;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.TelemetryEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DynamicSpeedResolverTest {

    @Mock
    private TelemetryEventRepository telemetryEventRepository;

    private static final Clock MIDDAY_CLOCK =
            Clock.fixed(Instant.parse("2026-06-15T13:00:00Z"), ZoneOffset.UTC);

    @Test
    void derivesSpeedFromNativeOsrmDistanceAndDuration() {
        AppRoutingProperties props = new AppRoutingProperties();
        DynamicSpeedResolver resolver = new DynamicSpeedResolver(props, telemetryEventRepository, MIDDAY_CLOCK);

        Shipment shipment = new Shipment();
        shipment.setShipmentCode("SHP-100");
        when(telemetryEventRepository
                .findTop20ByOrganizationIdAndEntityIdAndSpeedKmhIsNotNullOrderByTimestampDesc("DEFAULT", "SHP-100"))
                .thenReturn(List.of());

        // 150 km in 120 minutes -> 75.0 km/h
        OsrmClient.RouteResponse route = new OsrmClient.RouteResponse(
                List.of(), 150.0, 120.0);

        DynamicSpeedResolver.SpeedEstimate estimate = resolver.resolveSpeed(
                shipment, route, new DynamicSpeedResolver.SpeedContext(null, null, "LOW"));

        assertThat(estimate.speedSource()).isEqualTo("OSRM_NATIVE");
        assertThat(estimate.speedKmh()).isCloseTo(75.0, within(0.01));
        assertThat(estimate.variabilityCoefficient()).isCloseTo(0.14, within(0.001));
    }

    @Test
    void blendsLiveTelemetryEwmaWithNativeOsrmRoute() {
        AppRoutingProperties props = new AppRoutingProperties();
        props.getSpeed().setTelemetryEwmaAlpha(0.5);
        DynamicSpeedResolver resolver = new DynamicSpeedResolver(props, telemetryEventRepository, MIDDAY_CLOCK);

        Shipment shipment = new Shipment();
        shipment.setShipmentCode("SHP-LIVE");

        // Repository returns newest-first: [50.0 (newest), 40.0 (older)]
        TelemetryEvent newer = new TelemetryEvent();
        newer.setSpeedKmh(50.0);
        TelemetryEvent older = new TelemetryEvent();
        older.setSpeedKmh(40.0);
        when(telemetryEventRepository
                .findTop20ByOrganizationIdAndEntityIdAndSpeedKmhIsNotNullOrderByTimestampDesc("DEFAULT", "SHP-LIVE"))
                .thenReturn(List.of(newer, older));

        // Chronological EWMA: start=40.0, next=0.5*50 + 0.5*40 = 45.0
        // OSRM route: 65.0 km in 60 min = 65.0 km/h
        // Blended: 0.5*45 + 0.5*65 = 55.0 km/h
        OsrmClient.RouteResponse route = new OsrmClient.RouteResponse(
                List.of(), 65.0, 60.0);

        DynamicSpeedResolver.SpeedEstimate estimate = resolver.resolveSpeed(shipment, route, null);

        assertThat(estimate.speedSource()).isEqualTo("TELEMETRY_EWMA_BLENDED");
        assertThat(estimate.speedKmh()).isCloseTo(55.0, within(0.01));
    }

    @Test
    void appliesRoadClassVehicleClassAndCongestionMultipliersWhenOsrmAndTelemetryUnavailable() {
        AppRoutingProperties props = new AppRoutingProperties();
        DynamicSpeedResolver resolver = new DynamicSpeedResolver(props, telemetryEventRepository, MIDDAY_CLOCK);

        Vehicle heavyTruck = new Vehicle();
        heavyTruck.setVehicleClass("HEAVY_TRUCK");
        Shipment shipment = new Shipment();
        shipment.setShipmentCode("SHP-CONTEXT");
        shipment.setVehicle(heavyTruck);

        // HIGHWAY (78.0) * HEAVY_TRUCK (0.88) * HIGH congestion (0.62) = 42.5568 km/h
        DynamicSpeedResolver.SpeedEstimate estimate = resolver.resolveSpeed(
                shipment,
                null,
                new DynamicSpeedResolver.SpeedContext("HIGHWAY", null, "HIGH"));

        assertThat(estimate.speedSource()).isEqualTo("CONTEXT_FALLBACK");
        assertThat(estimate.speedKmh()).isCloseTo(78.0 * 0.88 * 0.62, within(0.01));
        assertThat(estimate.variabilityCoefficient()).isCloseTo(0.32, within(0.001));
    }

    @Test
    void fallsBackToConfiguredDefaultWhenNoMetadataAvailable() {
        AppRoutingProperties props = new AppRoutingProperties();
        props.getSpeed().setDefaultFallbackKmh(55.0);
        DynamicSpeedResolver resolver = new DynamicSpeedResolver(props, telemetryEventRepository, MIDDAY_CLOCK);

        DynamicSpeedResolver.SpeedEstimate estimate = resolver.resolveSpeed(null, null, null);

        assertThat(estimate.speedSource()).isEqualTo("CONFIGURED_FALLBACK");
        assertThat(estimate.speedKmh()).isCloseTo(55.0, within(0.01));
    }
}
