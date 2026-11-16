package com.leeyne.logistics.config;

import com.leeyne.logistics.service.PlanningJobClaimService;
import com.leeyne.logistics.service.PlanningJobProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.planning.fixed-worker.enabled", havingValue = "true")
public class FixedPlanningWorker {
    private final PlanningJobClaimService claims;
    private final PlanningJobProcessor processor;

    public FixedPlanningWorker(PlanningJobClaimService claims, PlanningJobProcessor processor) {
        this.claims = claims;
        this.processor = processor;
    }

    @Scheduled(fixedDelayString = "${app.planning.fixed-worker.poll-delay-ms:2000}")
    public void poll() {
        claims.claimNext().ifPresent(processor::process);
    }
}
