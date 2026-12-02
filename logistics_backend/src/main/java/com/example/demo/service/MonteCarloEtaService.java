package com.example.demo.service;

import com.example.demo.dto.EtaResult;
import com.example.demo.dto.EtaSimulationRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.springframework.stereotype.Service;

@Service
public class MonteCarloEtaService {

    public EtaResult simulate(EtaSimulationRequest request) {
        double distanceKm = request.getDistanceKm();
        double averageSpeedKmh = request.getAverageSpeedKmh();
        double cv = request.getVariabilityCoefficient() != null ? request.getVariabilityCoefficient() : 0.2;
        int simulations = request.getSimulations() != null ? request.getSimulations() : 10000;
        long seed = request.getSeed() != null ? request.getSeed() : System.currentTimeMillis();

        Random random = new Random(seed);
        double baseTimeHours = distanceKm / averageSpeedKmh;
        double stdDev = cv * baseTimeHours;

        List<Double> samples = new ArrayList<>(simulations);
        for (int i = 0; i < simulations; i++) {
            double sample = baseTimeHours + stdDev * random.nextGaussian();
            samples.add(Math.max(0.0, sample));
        }

        Collections.sort(samples);

        Instant now = Instant.now();
        double p50 = percentile(samples, 0.50);
        double p85 = percentile(samples, 0.85);
        double p95 = percentile(samples, 0.95);

        EtaResult result = new EtaResult();
        result.setDistanceKm(distanceKm);
        result.setAverageSpeedKmh(averageSpeedKmh);
        result.setBaseTimeHours(baseTimeHours);
        result.setP50Hours(round(p50, 4));
        result.setP85Hours(round(p85, 4));
        result.setP95Hours(round(p95, 4));
        result.setP50Eta(now.plusSeconds((long) (p50 * 3600)));
        result.setP85Eta(now.plusSeconds((long) (p85 * 3600)));
        result.setP95Eta(now.plusSeconds((long) (p95 * 3600)));
        result.setSimulations(simulations);
        result.setSeed(seed);
        return result;
    }

    private double percentile(List<Double> sorted, double p) {
        int n = sorted.size();
        if (n == 0) return 0.0;
        double rank = p * (n - 1);
        int lower = (int) Math.floor(rank);
        int upper = (int) Math.ceil(rank);
        if (lower == upper) return sorted.get(lower);
        double frac = rank - lower;
        return sorted.get(lower) * (1 - frac) + sorted.get(upper) * frac;
    }

    private double round(double value, int places) {
        double scale = Math.pow(10, places);
        return Math.round(value * scale) / scale;
    }
}
