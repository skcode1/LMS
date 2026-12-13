package com.example.demo.service;

import com.example.demo.config.SimulationProperties;
import com.example.demo.dto.EtaResult;
import com.example.demo.dto.EtaSimulationRequest;
import com.example.demo.entity.Location;
import com.example.demo.entity.Shipment;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.routing.AppRoutingProperties;
import com.example.demo.routing.DynamicSpeedResolver;
import com.example.demo.routing.OsrmClient;
import com.example.demo.security.TenantContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonteCarloEtaService {

    private static final int SECONDS_PER_HOUR = 3600;

    private final SimulationProperties simulationProperties;
    private final ShipmentRepository shipmentRepository;
    private final LocationRepository locationRepository;
    private final OsrmClient osrmClient;
    private final DynamicSpeedResolver dynamicSpeedResolver;
    private final MeterRegistry meterRegistry;
    private final ObservationRegistry observationRegistry;

    public MonteCarloEtaService() {
        this(new SimulationProperties(), null, null, null,
                new DynamicSpeedResolver(new AppRoutingProperties(), null, Clock.systemUTC()),
                null, null);
    }

    public MonteCarloEtaService(SimulationProperties simulationProperties,
                                ShipmentRepository shipmentRepository,
                                LocationRepository locationRepository,
                                OsrmClient osrmClient) {
        this(simulationProperties, shipmentRepository, locationRepository, osrmClient,
                new DynamicSpeedResolver(new AppRoutingProperties(), null, Clock.systemUTC()),
                null, null);
    }

    public MonteCarloEtaService(SimulationProperties simulationProperties,
                                ShipmentRepository shipmentRepository,
                                LocationRepository locationRepository,
                                OsrmClient osrmClient,
                                DynamicSpeedResolver dynamicSpeedResolver) {
        this(simulationProperties, shipmentRepository, locationRepository, osrmClient,
                dynamicSpeedResolver, null, null);
    }

    @Autowired
    public MonteCarloEtaService(SimulationProperties simulationProperties,
                                ShipmentRepository shipmentRepository,
                                LocationRepository locationRepository,
                                OsrmClient osrmClient,
                                ObjectProvider<DynamicSpeedResolver> speedResolverProvider,
                                ObjectProvider<MeterRegistry> meterRegistryProvider,
                                ObjectProvider<ObservationRegistry> observationRegistryProvider) {
        this(
                simulationProperties,
                shipmentRepository,
                locationRepository,
                osrmClient,
                speedResolverProvider != null
                        ? speedResolverProvider.getIfAvailable(() ->
                                new DynamicSpeedResolver(new AppRoutingProperties(), null, Clock.systemUTC()))
                        : new DynamicSpeedResolver(new AppRoutingProperties(), null, Clock.systemUTC()),
                meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null,
                observationRegistryProvider != null ? observationRegistryProvider.getIfAvailable() : null
        );
    }

    MonteCarloEtaService(SimulationProperties simulationProperties,
                         ShipmentRepository shipmentRepository,
                         LocationRepository locationRepository,
                         OsrmClient osrmClient,
                         DynamicSpeedResolver dynamicSpeedResolver,
                         MeterRegistry meterRegistry,
                         ObservationRegistry observationRegistry) {
        this.simulationProperties = simulationProperties != null ? simulationProperties : new SimulationProperties();
        this.shipmentRepository = shipmentRepository;
        this.locationRepository = locationRepository;
        this.osrmClient = osrmClient;
        this.dynamicSpeedResolver = dynamicSpeedResolver != null
                ? dynamicSpeedResolver
                : new DynamicSpeedResolver(new AppRoutingProperties(), null, Clock.systemUTC());
        this.meterRegistry = meterRegistry;
        this.observationRegistry = observationRegistry != null ? observationRegistry : ObservationRegistry.NOOP;
    }

    @Transactional(readOnly = true)
    public EtaResult simulateForShipment(Long shipmentId, Integer simulations, Long seed) {
        EtaSimulationRequest request = new EtaSimulationRequest();
        request.setShipmentId(shipmentId);
        request.setSimulations(simulations);
        request.setSeed(seed);
        return simulate(request);
    }

    @Transactional(readOnly = true)
    public EtaResult simulate(EtaSimulationRequest request) {
        ObservationRegistry registry = observationRegistry != null ? observationRegistry : ObservationRegistry.NOOP;
        return Observation.createNotStarted("eta.simulation", registry)
                .observe(() -> executeSimulation(request));
    }

    private EtaResult executeSimulation(EtaSimulationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Simulation request must not be null");
        }

        int simulations = resolveSimulations(request.getSimulations());
        long seed = resolveSeed(request.getSeed());

        ResolvedContext ctx = resolveSimulationContext(request);
        double distanceKm = ctx.distanceKm();
        double averageSpeedKmh = ctx.averageSpeedKmh();
        double cv = request.getVariabilityCoefficient() != null
                ? request.getVariabilityCoefficient()
                : ctx.variabilityCoefficient();

        double baseTimeHours = distanceKm <= 0.0 ? 0.0 : distanceKm / averageSpeedKmh;
        double stdDev = cv * baseTimeHours;

        SplittableRandom random = new SplittableRandom(seed);
        List<Double> samples = new ArrayList<>(simulations);
        for (int i = 0; i < simulations; i++) {
            double sample = baseTimeHours == 0.0 ? 0.0 : baseTimeHours + stdDev * nextGaussian(random);
            samples.add(Math.max(0.0, sample));
        }

        Collections.sort(samples);

        Instant now = Instant.now();
        double p50 = percentile(samples, 0.50);
        double p85 = percentile(samples, 0.85);
        double p95 = percentile(samples, 0.95);

        EtaResult result = new EtaResult();
        result.setShipmentId(ctx.shipmentId());
        result.setShipmentCode(ctx.shipmentCode());
        result.setDistanceKm(round(distanceKm, 2));
        result.setAverageSpeedKmh(round(averageSpeedKmh, 2));
        result.setBaseTimeHours(round(baseTimeHours, 4));
        result.setP50Hours(round(p50, 4));
        result.setP85Hours(round(p85, 4));
        result.setP95Hours(round(p95, 4));
        result.setP50Eta(now.plusSeconds((long) (p50 * SECONDS_PER_HOUR)));
        result.setP85Eta(now.plusSeconds((long) (p85 * SECONDS_PER_HOUR)));
        result.setP95Eta(now.plusSeconds((long) (p95 * SECONDS_PER_HOUR)));
        result.setSimulations(simulations);
        result.setSeed(seed);
        result.setRoutingSource(ctx.routingSource());
        result.setFallback(ctx.fallback());
        result.setWarning(ctx.warning());

        recordSimulationMetric(ctx.routingSource());
        return result;
    }

    private void recordSimulationMetric(String routingSource) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("eta.simulations.total")
                .description("Total Monte Carlo ETA simulations executed")
                .tag("routing_source", routingSource != null ? routingSource : "UNKNOWN")
                .register(meterRegistry)
                .increment();
    }

    private ResolvedContext resolveSimulationContext(EtaSimulationRequest request) {
        DynamicSpeedResolver.SpeedContext speedContext = new DynamicSpeedResolver.SpeedContext(
                request.getRoadClass(),
                request.getVehicleClass(),
                request.getCongestionLevel());

        if (request.getShipmentId() == null) {
            if (request.getDistanceKm() == null || request.getDistanceKm() <= 0.0) {
                throw new IllegalArgumentException("Either shipmentId or positive distanceKm must be provided");
            }
            double speed;
            double variance = simulationProperties.getDefaultVariabilityCoefficient();
            if (request.getAverageSpeedKmh() != null) {
                speed = request.getAverageSpeedKmh();
            } else if (request.getRoadClass() != null
                    || request.getVehicleClass() != null
                    || request.getCongestionLevel() != null) {
                DynamicSpeedResolver.SpeedEstimate est =
                        dynamicSpeedResolver.resolveSpeed(null, null, speedContext);
                speed = est.speedKmh();
                variance = est.variabilityCoefficient();
            } else {
                speed = dynamicSpeedResolver.resolveFallbackSpeedKmh();
            }
            if (speed <= 0.0) {
                throw new IllegalArgumentException("averageSpeedKmh must be positive");
            }
            return new ResolvedContext(
                    null, null, request.getDistanceKm(), speed, variance,
                    "REQUEST_OVERRIDE", false, null);
        }

        if (shipmentRepository == null) {
            throw new IllegalStateException("ShipmentRepository is required for shipment-based simulation");
        }

        String orgId = TenantContext.resolveCurrentOrganizationId();
        com.example.demo.security.CustomUserDetails currentUser = TenantContext.resolveCurrentUser();
        boolean isCustomer = currentUser != null && currentUser.getUser() != null
                && currentUser.getUser().getRole() == com.example.demo.entity.User.Role.CUSTOMER;
        Shipment shipment = (isCustomer
                ? shipmentRepository.findByIdAndOrganizationIdAndOwnerUserId(
                        request.getShipmentId(), orgId, currentUser.getId() != null ? currentUser.getId() : -1L)
                : shipmentRepository.findByIdAndOrganizationId(request.getShipmentId(), orgId))
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + request.getShipmentId()));

        Coordinates coords = resolveCoordinates(shipment);
        OsrmClient.RouteResponse route = null;
        if (coords != null && osrmClient != null) {
            route = osrmClient.getRoute(coords.sourceLng(), coords.sourceLat(), coords.destLng(), coords.destLat());
        }

        double progressFraction = Math.min(100, Math.max(0, shipment.getProgress() != null ? shipment.getProgress() : 0)) / 100.0;
        double distanceKm;
        if (request.getDistanceKm() != null) {
            distanceKm = request.getDistanceKm();
        } else if (route != null) {
            distanceKm = shipment.getStatus() == Shipment.Status.DELIVERED || progressFraction >= 1.0
                    ? 0.0
                    : Math.max(0.0, route.distanceKm() * (1.0 - progressFraction));
        } else {
            throw new IllegalArgumentException("Unable to determine route coordinates for shipment: " + shipment.getId());
        }

        DynamicSpeedResolver.SpeedEstimate estimate =
                dynamicSpeedResolver.resolveSpeed(shipment, route, speedContext);
        double speedKmh = request.getAverageSpeedKmh() != null
                ? request.getAverageSpeedKmh()
                : estimate.speedKmh();
        double variance = estimate.variabilityCoefficient();

        return new ResolvedContext(
                shipment.getId(),
                shipment.getShipmentCode(),
                distanceKm,
                speedKmh,
                variance,
                route != null ? route.routingSource() : estimate.speedSource(),
                route != null && route.fallback(),
                route != null ? route.warning() : null
        );
    }

    private Coordinates resolveCoordinates(Shipment shipment) {
        Double srcLat = shipment.getSourceLat();
        Double srcLng = shipment.getSourceLng();
        Double dstLat = shipment.getDestLat();
        Double dstLng = shipment.getDestLng();

        String orgId = TenantContext.normalizeOrganizationId(shipment.getOrganizationId());
        if ((srcLat == null || srcLng == null) && locationRepository != null && shipment.getOrigin() != null) {
            Location originLoc = locationRepository.findByCityIgnoreCaseAndOrganizationId(shipment.getOrigin(), orgId)
                    .orElse(null);
            if (originLoc != null) {
                srcLat = originLoc.getLatitude();
                srcLng = originLoc.getLongitude();
            }
        }
        if ((dstLat == null || dstLng == null) && locationRepository != null && shipment.getDestination() != null) {
            Location destLoc = locationRepository.findByCityIgnoreCaseAndOrganizationId(shipment.getDestination(), orgId)
                    .orElse(null);
            if (destLoc != null) {
                dstLat = destLoc.getLatitude();
                dstLng = destLoc.getLongitude();
            }
        }

        if (srcLat == null || srcLng == null || dstLat == null || dstLng == null) {
            return null;
        }
        return new Coordinates(srcLat, srcLng, dstLat, dstLng);
    }

    private int resolveSimulations(Integer requested) {
        if (requested == null) {
            return simulationProperties.getDefaultIterations();
        }
        if (requested < 1 || requested > simulationProperties.getMaxIterations()) {
            throw new IllegalArgumentException("simulations must be between 1 and " + simulationProperties.getMaxIterations());
        }
        return requested;
    }

    private long resolveSeed(Long requestedSeed) {
        if (requestedSeed != null) {
            return requestedSeed;
        }
        if (simulationProperties.getDeterministicSeed() != null) {
            return simulationProperties.getDeterministicSeed();
        }
        return ThreadLocalRandom.current().nextLong();
    }

    private double nextGaussian(SplittableRandom random) {
        double u1 = Math.max(1e-12, random.nextDouble());
        double u2 = random.nextDouble();
        return Math.sqrt(-2.0 * Math.log(u1)) * Math.cos(2.0 * Math.PI * u2);
    }

    private double percentile(List<Double> sorted, double p) {
        if (sorted.isEmpty()) {
            return 0.0;
        }
        int idx = (int) Math.min(sorted.size() - 1, Math.floor(p * (sorted.size() - 1)));
        return sorted.get(idx);
    }

    private double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }

    private record Coordinates(double sourceLat, double sourceLng, double destLat, double destLng) {
    }

    private record ResolvedContext(Long shipmentId,
                                   String shipmentCode,
                                   double distanceKm,
                                   double averageSpeedKmh,
                                   double variabilityCoefficient,
                                   String routingSource,
                                   boolean fallback,
                                   String warning) {
    }
}
