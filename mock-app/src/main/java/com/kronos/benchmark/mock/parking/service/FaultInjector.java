package com.kronos.benchmark.mock.parking.service;

import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.model.Fault;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Decides when an enabled mistake happens: at the first chance, then at every fifth. */
@Component
@Slf4j
public class FaultInjector {

    private static final int INTERVAL = 5;

    private final Set<Fault> enabled;
    private final Map<Fault, AtomicLong> chances = new EnumMap<>(Fault.class);

    FaultInjector(ParkingProperties properties) {
        this.enabled = properties.faults();
        for (Fault fault : Fault.values()) {
            chances.put(fault, new AtomicLong());
        }
        if (!enabled.isEmpty()) {
            LOG.warn("This application makes mistakes on purpose: {}", enabled);
        }
    }

    public boolean isEnabled(Fault fault) {
        return enabled.contains(fault);
    }

    /** Call this only where the mistake is possible. */
    public boolean strikes(Fault fault) {
        return isEnabled(fault) && chances.get(fault).getAndIncrement() % INTERVAL == 0;
    }
}
