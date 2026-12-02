package com.leeyne.logistics.service;

import com.leeyne.logistics.mapper.PlanningJobMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class PlanningJobClaimService {      // 作业领取
    // 暂定5分钟，根据求解器执行时间调整。
    private static final int LEASE_SECONDS = 300;
    private final PlanningJobMapper planningJobMapper;

    public PlanningJobClaimService(PlanningJobMapper planningJobMapper) {
        this.planningJobMapper = planningJobMapper;
    }

    public record ClaimedJob(long jobId, String executionToken) {}

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<ClaimedJob> claimNext() {
        Long jobId = planningJobMapper.findNextClaimableId();
        if (jobId == null) return Optional.empty();

        String executionToken = UUID.randomUUID().toString();

        if (planningJobMapper.claim(jobId, executionToken, LEASE_SECONDS) != 1) {
            return Optional.empty();        // 没有领取到，下一轮继续检查
        }

        return Optional.of(new ClaimedJob(jobId, executionToken));
    }
}
