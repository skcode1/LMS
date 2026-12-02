package com.example.demo.service;

import com.example.demo.dto.EtaResult;
import com.example.demo.dto.EtaSimulationRequest;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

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
    void simulate_defaults() {
        EtaSimulationRequest req = new EtaSimulationRequest();
        req.setDistanceKm(120.0);
        req.setAverageSpeedKmh(60.0);
        EtaResult r = service.simulate(req);
        assertEquals(2.0, r.getBaseTimeHours(), 0.001);
        assertNotNull(r.getSeed());
        assertTrue(r.getSimulations() > 0);
    }
}
