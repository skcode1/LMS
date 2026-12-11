package com.example.demo.service;

import com.example.demo.config.SimulationProperties;
import com.example.demo.dto.EtaResult;
import com.example.demo.dto.EtaSimulationRequest;
import com.example.demo.entity.Location;
import com.example.demo.entity.Shipment;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.routing.OsrmClient;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MonteCarloEtaServiceTest {

    private final MonteCarloEtaService service = new MonteCarloEtaService();

    @Test
    void simulate_withFixedSeed_isDeterministic() {
        EtaSimulationRequest req = new EtaSimulationRequest();
        req.setDistanceKm(1000.0);
        req.setAverageSpeedKmh(60.0);
        req.setVariabilityCoefficient(0.2);
        req.setSimulations(5000);
        req.setSeed(12345L);

        EtaResult r1 = service.simulate(req);
        EtaResult r2 = service.simulate(req);

        assertEquals(r1.getP50Hours(), r2.getP50Hours());
        assertEquals(r1.getP85Hours(), r2.getP85Hours());
        assertEquals(r1.getP95Hours(), r2.getP95Hours());
        assertEquals(r1.getSeed(), r2.getSeed());
        assertEquals(1000.0 / 60.0, r1.getBaseTimeHours(), 0.001);
    }

    @Test
    void simulate_percentilesAreOrdered() {
        EtaSimulationRequest req = new EtaSimulationRequest();
        req.setDistanceKm(600.0);
        req.setAverageSpeedKmh(60.0);
        req.setSeed(99L);
        EtaResult r = service.simulate(req);

        assertTrue(r.getP50Hours() <= r.getP85Hours());
        assertTrue(r.getP85Hours() <= r.getP95Hours());
        assertTrue(r.getP50Hours() > 0);
        assertNotNull(r.getP50Eta());
        assertNotNull(r.getP95Eta());
    }

    @Test
    void simulate_higherVariability_widerSpread() {
        EtaSimulationRequest low = new EtaSimulationRequest();
        low.setDistanceKm(600.0); low.setAverageSpeedKmh(60.0);
        low.setVariabilityCoefficient(0.1); low.setSeed(7L);

        EtaSimulationRequest high = new EtaSimulationRequest();
        high.setDistanceKm(600.0); high.setAverageSpeedKmh(60.0);
        high.setVariabilityCoefficient(0.5); high.setSeed(7L);

        EtaResult rLow = service.simulate(low);
        EtaResult rHigh = service.simulate(high);

        assertTrue(rHigh.getP95Hours() - rHigh.getP50Hours() >
                   rLow.getP95Hours() - rLow.getP50Hours());
    }

    @Test
    void simulate_defaultsUseConfiguredIterationsAndRandomSeed() {
        EtaSimulationRequest req = new EtaSimulationRequest();
        req.setDistanceKm(110.0);
        EtaResult r = service.simulate(req);

        assertEquals(3000, r.getSimulations());
        assertEquals(55.0, r.getAverageSpeedKmh());
        assertEquals(2.0, r.getBaseTimeHours(), 0.001);
        assertNotNull(r.getSeed());
        assertEquals("REQUEST_OVERRIDE", r.getRoutingSource());
    }

    @Test
    void simulateForShipment_derivesDistanceProgressAndSpeedFromRouteAndLocations() {
        SimulationProperties props = new SimulationProperties();
        props.setDefaultIterations(2500);

        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        LocationRepository locationRepo = mock(LocationRepository.class);
        OsrmClient osrmClient = mock(OsrmClient.class);

        Shipment shipment = new Shipment("SHP-LIVE-9", "Chennai", "Bengaluru");
        shipment.setId(9L);
        shipment.setProgress(25);
        when(shipmentRepo.findByIdAndOrganizationId(9L, "DEFAULT")).thenReturn(Optional.of(shipment));

        Location chennai = new Location();
        chennai.setCity("Chennai");
        chennai.setLatitude(13.0827);
        chennai.setLongitude(80.2707);
        Location bengaluru = new Location();
        bengaluru.setCity("Bengaluru");
        bengaluru.setLatitude(12.9716);
        bengaluru.setLongitude(77.5946);
        when(locationRepo.findByCityIgnoreCaseAndOrganizationId("Chennai", "DEFAULT")).thenReturn(Optional.of(chennai));
        when(locationRepo.findByCityIgnoreCaseAndOrganizationId("Bengaluru", "DEFAULT")).thenReturn(Optional.of(bengaluru));

        // Route is 350 km in 300 min -> implied speed 70.0 km/h; remaining at 25% progress = 262.5 km
        when(osrmClient.getRoute(80.2707, 13.0827, 77.5946, 12.9716))
                .thenReturn(new OsrmClient.RouteResponse(
                        List.of(new double[]{80.2707, 13.0827}, new double[]{77.5946, 12.9716}),
                        350.0,
                        300.0,
                        false,
                        "OSRM",
                        null));

        MonteCarloEtaService shipmentEtaService =
                new MonteCarloEtaService(props, shipmentRepo, locationRepo, osrmClient);

        EtaResult res = shipmentEtaService.simulateForShipment(9L, null, null);

        assertEquals(9L, res.getShipmentId());
        assertEquals("SHP-LIVE-9", res.getShipmentCode());
        assertEquals(262.5, res.getDistanceKm(), 0.01);
        assertEquals(70.0, res.getAverageSpeedKmh(), 0.01);
        assertEquals(2500, res.getSimulations());
        assertEquals("OSRM", res.getRoutingSource());
        assertFalse(res.isFallback());
        assertEquals(262.5 / 70.0, res.getBaseTimeHours(), 0.001);
    }

    @Test
    void simulate_rejectsMissingDistanceWithoutShipmentIdAndExcessiveIterations() {
        EtaSimulationRequest missingDistance = new EtaSimulationRequest();
        assertThrows(IllegalArgumentException.class, () -> service.simulate(missingDistance));

        EtaSimulationRequest tooMany = new EtaSimulationRequest();
        tooMany.setDistanceKm(100.0);
        tooMany.setSimulations(50001);
        assertThrows(IllegalArgumentException.class, () -> service.simulate(tooMany));
    }
}
