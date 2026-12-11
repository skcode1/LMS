package com.example.demo.routing;

import com.example.demo.entity.Shipment;
import com.example.demo.entity.TelemetryEvent;
import com.example.demo.repository.TelemetryEventRepository;
import com.example.demo.security.TenantContext;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Resolves effective shipment speed and speed variance in strict priority order:
 * 1) OSRM native route distance/duration,
 * 2) Live telemetry EWMA speed blended with route context,
 * 3) Configured road-class, vehicle-class, and congestion multipliers.
 */
@Service
public class DynamicSpeedResolver {

    private static final double METERS_PER_KILOMETER = 1000.0;
    private static final int SECONDS_PER_MINUTE = 60;
    private static final double MPS_TO_KMH = 3.6;

    private final AppRoutingProperties routingProperties;
    private final TelemetryEventRepository telemetryEventRepository;
    private final Clock clock;

    @Autowired
    public DynamicSpeedResolver(AppRoutingProperties routingProperties,
                                ObjectProvider<TelemetryEventRepository> telemetryRepositoryProvider) {
        this(routingProperties,
                telemetryRepositoryProvider != null ? telemetryRepositoryProvider.getIfAvailable() : null,
                Clock.systemUTC());
    }

    public DynamicSpeedResolver(AppRoutingProperties routingProperties,
                                TelemetryEventRepository telemetryEventRepository,
                                Clock clock) {
        this.routingProperties = routingProperties != null ? routingProperties : new AppRoutingProperties();
        this.telemetryEventRepository = telemetryEventRepository;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public SpeedEstimate resolveSpeed(Shipment shipment,
                                      OsrmClient.RouteResponse route,
                                      SpeedContext context) {
        AppRoutingProperties.Speed speedCfg = routingProperties.getSpeed();
        double minKmh = speedCfg.getMinSpeedKmh();
        double maxKmh = speedCfg.getMaxSpeedKmh();
        double alpha = speedCfg.getTelemetryEwmaAlpha();

        TelemetryStats telemetryStats = computeTelemetryEwma(shipment, minKmh, maxKmh, alpha);

        boolean hasNativeOsrm = route != null && !route.fallback()
                && route.distanceKm() > 0.0 && route.durationMinutes() > 0.0;

        if (hasNativeOsrm) {
            double distanceMeters = route.distanceKm() * METERS_PER_KILOMETER;
            double durationSeconds = route.durationMinutes() * SECONDS_PER_MINUTE;
            double osrmSpeedKmh = clamp((distanceMeters / durationSeconds) * MPS_TO_KMH, minKmh, maxKmh);

            if (telemetryStats != null) {
                double blended = clamp(
                        alpha * telemetryStats.ewmaKmh() + (1.0 - alpha) * osrmSpeedKmh,
                        minKmh,
                        maxKmh);
                double variance = resolveVariance(context, telemetryStats.observedCv());
                return new SpeedEstimate(blended, variance, "TELEMETRY_EWMA_BLENDED");
            }
            return new SpeedEstimate(osrmSpeedKmh, resolveVariance(context, null), "OSRM_NATIVE");
        }

        if (telemetryStats != null) {
            double variance = resolveVariance(context, telemetryStats.observedCv());
            return new SpeedEstimate(telemetryStats.ewmaKmh(), variance, "TELEMETRY_EWMA");
        }

        return resolveContextFallback(shipment, context, minKmh, maxKmh);
    }

    public double resolveFallbackSpeedKmh() {
        Double configured = routingProperties.getSpeed().getDefaultFallbackKmh();
        if (configured == null || configured <= 0.0) {
            throw new IllegalStateException("app.routing.speed.default-fallback-kmh must be positive");
        }
        return clamp(
                configured,
                routingProperties.getSpeed().getMinSpeedKmh(),
                routingProperties.getSpeed().getMaxSpeedKmh());
    }

    private SpeedEstimate resolveContextFallback(Shipment shipment,
                                               SpeedContext context,
                                               double minKmh,
                                               double maxKmh) {
        AppRoutingProperties.Speed speedCfg = routingProperties.getSpeed();
        String roadClass = normalizeKey(context != null ? context.roadClass() : null);
        String vehicleClass = normalizeKey(context != null ? context.vehicleClass() : null);
        if (vehicleClass == null && shipment != null && shipment.getVehicle() != null) {
            vehicleClass = normalizeKey(shipment.getVehicle().getVehicleClass());
        }
        String congestionLevel = normalizeKey(context != null ? context.congestionLevel() : null);

        if (roadClass == null && vehicleClass == null && congestionLevel == null) {
            double fallbackKmh = resolveFallbackSpeedKmh();
            return new SpeedEstimate(fallbackKmh, resolveVariance(context, null), "CONFIGURED_FALLBACK");
        }

        if (congestionLevel == null) {
            congestionLevel = inferCongestionLevelFromClock();
        }

        Double roadBase = roadClass != null ? lookupIgnoreCase(speedCfg.getProfileByRoadClass(), roadClass) : null;
        double baseSpeed = roadBase != null && roadBase > 0.0 ? roadBase : resolveFallbackSpeedKmh();

        double vehicleMult = vehicleClass != null
                ? defaultOne(lookupIgnoreCase(speedCfg.getVehicleClassMultipliers(), vehicleClass))
                : 1.0;
        double congestionMult = congestionLevel != null
                ? defaultOne(lookupIgnoreCase(speedCfg.getCongestionMultipliers(), congestionLevel))
                : 1.0;

        double effective = clamp(baseSpeed * vehicleMult * congestionMult, minKmh, maxKmh);
        double variance = resolveVariance(new SpeedContext(roadClass, vehicleClass, congestionLevel), null);
        return new SpeedEstimate(effective, variance, "CONTEXT_FALLBACK");
    }

    private TelemetryStats computeTelemetryEwma(Shipment shipment,
                                                double minKmh,
                                                double maxKmh,
                                                double alpha) {
        if (shipment == null || telemetryEventRepository == null) {
            return null;
        }
        String orgId = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
        List<TelemetryEvent> recentDesc = new ArrayList<>();
        if (shipment.getShipmentCode() != null && !shipment.getShipmentCode().isBlank()) {
            recentDesc.addAll(telemetryEventRepository
                    .findTop20ByOrganizationIdAndEntityIdAndSpeedKmhIsNotNullOrderByTimestampDesc(
                            orgId, shipment.getShipmentCode()));
        }
        if (recentDesc.isEmpty() && shipment.getId() != null) {
            recentDesc.addAll(telemetryEventRepository
                    .findTop20ByOrganizationIdAndEntityIdAndSpeedKmhIsNotNullOrderByTimestampDesc(
                            orgId, String.valueOf(shipment.getId())));
        }
        if (recentDesc.isEmpty()) {
            return null;
        }

        // Reverse so samples are ordered oldest -> newest for chronological EWMA smoothing
        Collections.reverse(recentDesc);
        List<Double> samples = new ArrayList<>();
        for (TelemetryEvent ev : recentDesc) {
            if (ev.getSpeedKmh() != null && ev.getSpeedKmh() > 0.0) {
                samples.add(clamp(ev.getSpeedKmh(), minKmh, maxKmh));
            }
        }
        if (samples.isEmpty()) {
            return null;
        }

        double ewma = samples.get(0);
        for (int i = 1; i < samples.size(); i++) {
            ewma = alpha * samples.get(i) + (1.0 - alpha) * ewma;
        }

        Double observedCv = null;
        if (samples.size() >= 2 && ewma > 0.0) {
            double sum = 0.0;
            for (double v : samples) {
                sum += v;
            }
            double mean = sum / samples.size();
            double sqDiff = 0.0;
            for (double v : samples) {
                double diff = v - mean;
                sqDiff += diff * diff;
            }
            double stdDev = Math.sqrt(sqDiff / samples.size());
            observedCv = Math.max(0.05, Math.min(0.60, stdDev / Math.max(mean, 1.0)));
        }
        return new TelemetryStats(clamp(ewma, minKmh, maxKmh), observedCv);
    }

    private double resolveVariance(SpeedContext context, Double observedCv) {
        String congestionLevel = normalizeKey(context != null ? context.congestionLevel() : null);
        if (congestionLevel == null) {
            congestionLevel = inferCongestionLevelFromClock();
        }
        Double configured = lookupIgnoreCase(routingProperties.getSpeed().getCongestionVarianceByLevel(), congestionLevel);
        double baseVariance = configured != null && configured > 0.0 ? configured : 0.2;
        if (observedCv != null) {
            return (observedCv + baseVariance) / 2.0;
        }
        return baseVariance;
    }

    private String inferCongestionLevelFromClock() {
        int hour = clock.instant().atZone(ZoneOffset.UTC).getHour();
        if ((hour >= 8 && hour <= 10) || (hour >= 17 && hour <= 20)) {
            return "HIGH";
        }
        if (hour >= 11 && hour <= 16) {
            return "MODERATE";
        }
        return "LOW";
    }

    private static Double lookupIgnoreCase(Map<String, Double> map, String key) {
        if (map == null || key == null) {
            return null;
        }
        Double exact = map.get(key);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, Double> entry : map.entrySet()) {
            if (entry.getKey() != null && entry.getKey().trim().toUpperCase(Locale.ROOT).equals(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static double defaultOne(Double val) {
        return val != null && val > 0.0 ? val : 1.0;
    }

    private static String normalizeKey(String raw) {
        return raw != null && !raw.isBlank() ? raw.trim().toUpperCase(Locale.ROOT) : null;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private record TelemetryStats(double ewmaKmh, Double observedCv) {
    }

    public record SpeedContext(String roadClass, String vehicleClass, String congestionLevel) {
    }

    public record SpeedEstimate(double speedKmh, double variabilityCoefficient, String speedSource) {
    }
}
