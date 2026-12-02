package com.leeyne.logistics.config;

import com.leeyne.logistics.mapper.DispatchSimulationMapper;
import com.leeyne.logistics.service.DispatchSimulationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.simulation.enabled", havingValue = "true", matchIfMissing = true)
public class DispatchSimulationWorker {
    private static final Logger log = LoggerFactory.getLogger(DispatchSimulationWorker.class);
    private static final int PAGE_SIZE = 100;
    private final DispatchSimulationMapper simulation;
    private final DispatchSimulationService service;

    public DispatchSimulationWorker(DispatchSimulationMapper simulation, DispatchSimulationService service) {
        this.simulation = simulation;
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.simulation.poll-delay-ms:5000}")
    public void poll() {
        var simulationTime = simulation.currentUtcTime();
        long lastBatchId = 0;
        while (true) {
            var batchIds = simulation.findDueBatchIds(simulationTime, lastBatchId, PAGE_SIZE);
            for (long batchId : batchIds) {
                try {
                    service.advanceBatch(batchId, simulationTime);
                } catch (RuntimeException e) {
                    log.error("Dispatch simulation failed for batch {}", batchId, e);
                }
                lastBatchId = batchId;
            }
            if (batchIds.size() < PAGE_SIZE) return;
        }
    }
}
