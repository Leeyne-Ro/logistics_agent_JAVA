package com.leeyne.logistics.service;

import com.leeyne.logistics.entity.PlanningJob;
import com.leeyne.logistics.mapper.PlanningJobMapper;
import com.leeyne.logistics.service.PlanningJobClaimService.ClaimedJob;
import com.leeyne.logistics.service.PlanningJobService.PlanningInputSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class PlanningJobProcessor {
    private static final Logger log = LoggerFactory.getLogger(PlanningJobProcessor.class);

    private final PlanningJobMapper planningJobMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final FixedMatrixPlanningSolver solver = new FixedMatrixPlanningSolver();

    public PlanningJobProcessor(PlanningJobMapper planningJobMapper, ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.planningJobMapper = planningJobMapper;
        this.objectMapper = objectMapper;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void process(ClaimedJob claim) {
        PlanningJob job = planningJobMapper.findActiveExecution(claim.jobId(), claim.executionToken());
        if (job == null) return;

        String inputSnapshot = job.getInputSnapshot();      // JSON格式
        // 转为JAVA对象
        PlanningInputSnapshot input = objectMapper.readValue(inputSnapshot, PlanningInputSnapshot.class);


    }
}
