package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.PlanningSubmitRequest;
import com.leeyne.logistics.dto.response.PlanningAdoptResponse;
import com.leeyne.logistics.dto.response.PlanningJobResponse;
import com.leeyne.logistics.dto.response.PlanningSubmitResponse;
import com.leeyne.logistics.service.PlanningJobService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping
public class PlanningJobController {
    private final PlanningJobService planningJobService;

    public PlanningJobController(PlanningJobService planningJobService) {
        this.planningJobService = planningJobService;
    }

    @PostMapping("/planning-jobs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PlanningSubmitResponse submit(@Valid @RequestBody PlanningSubmitRequest request) {
        return PlanningSubmitResponse.from(planningJobService.submit(request));
    }

    @GetMapping("/planning-jobs")
    public PageResponse<PlanningJobResponse> getJobPage(
            @RequestParam(name = "warehouseId", required = false) Long warehouseId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return planningJobService.getJobPage(warehouseId, page, size);
    }

    @GetMapping("/planning-jobs/{jobId}/result")
    public JsonNode getJobResult(@PathVariable("jobId") long jobId) {
        return planningJobService.getJobResult(jobId);
    }

    @GetMapping("/planning-jobs/{jobId}/map-data")
    public JsonNode getJobMapData(@PathVariable("jobId") long jobId) {
        return planningJobService.getJobMapData(jobId);
    }

    @PostMapping("/planning-jobs/{jobId}/adopt")
    public PlanningAdoptResponse adopt(@PathVariable("jobId") long jobId) {
        return planningJobService.adopt(jobId);
    }

    @DeleteMapping("/planning-jobs/{jobId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteJob(@PathVariable("jobId") long jobId) {
        planningJobService.deleteJob(jobId);
    }

}
