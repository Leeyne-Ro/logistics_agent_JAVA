package com.leeyne.logistics.integration;

import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.PlanningJobMapper;
import com.leeyne.logistics.service.AmapClient;
import com.leeyne.logistics.service.PlanningJobClaimService;
import com.leeyne.logistics.service.PlanningJobProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PlanningMapSnapshotIntegrationTest extends MySqlIntegrationSupport {
    @MockitoBean AmapClient amap;
    @Autowired PlanningJobProcessor processor;
    @Autowired PlanningJobClaimService claims;
    @Autowired PlanningJobMapper jobs;

    private long warehouse;
    private long jobId;
    private static final String ROAD_RESPONSE = """
            {"status":"1","route":{"paths":[{"steps":[
              {"polyline":"119.296494,26.074508;119.298,26.075"},
              {"polyline":"119.298,26.075;119.3,26.08"}
            ]}]}}
            """;

    @BeforeEach
    void prepareJob() throws Exception {
        warehouse = warehouseId();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", warehouse);
        long store = data(send(HttpMethod.POST, "/stores", Map.of("name", "Map shop", "address", "Map address",
                "longitude", 119.3, "latitude", 26.08), 201)).path("id").asLong();
        var departure = OffsetDateTime.now(ZoneOffset.ofHours(8)).plusDays(1)
                .withHour(8).withMinute(0).withSecond(0).withNano(0);
        long task = data(send(HttpMethod.POST, "/tasks", Map.of("warehouseId", warehouse, "storeId", store,
                "businessDate", departure.toLocalDate().toString(), "weightKg", 100, "volumeM3", 1,
                "receiveWindowStart", "09:00:00", "receiveWindowEnd", "12:00:00", "serviceDurationSeconds", 900), 201))
                .path("id").asLong();
        send(HttpMethod.PATCH, "/tasks/" + task + "/ready", Map.of("version", 1), 200);
        long vehicle = data(send(HttpMethod.POST, "/vehicles", Map.of("plateNumber", "MAP001",
                "warehouseId", warehouse, "capacityWeightKg", 1000, "capacityVolumeM3", 10), 201)).path("id").asLong();
        long driver = user("map_driver", "13800000001", "driver", warehouse).path("id").asLong();
        jobId = data(send(HttpMethod.POST, "/planning-jobs", Map.of("requestKey", "map-test", "taskIds", List.of(task),
                "plannedDepartureAt", departure.toString(), "vehicles", List.of(Map.of("vehicleId", vehicle,
                        "driverId", driver, "latestReturnAt", departure.plusHours(4).toString()))), 202)).path("jobId").asLong();
        processor.process(claims.claimNext().orElseThrow());
        assertEquals("succeeded", jdbc.queryForObject("SELECT status FROM planning_jobs WHERE id=?", String.class, jobId));
        // Exercise real map persistence using a deterministic computed route and mocked road responses.
        jdbc.update("UPDATE planning_job_results SET result_snapshot=JSON_SET(result_snapshot,'$.source','amap_driving') WHERE job_id=?", jobId);
        when(amap.get(eq("/v5/direction/driving"), anyMap())).thenReturn(ROAD_RESPONSE);
    }

    @Test
    void refreshAndAdoptionReuseThePersistedMap() throws Exception {
        var first = mapResponse();
        assertEquals(1, first.path("routes").size());
        assertEquals(2, first.path("routes").get(0).path("segments").size());
        assertEquals(3, first.path("routes").get(0).path("segments").get(0).size());
        verify(amap, times(2)).get(eq("/v5/direction/driving"), anyMap());
        assertNotNull(storedMap());

        // Remove all simulated HTTP-client state; later calls must rely on MySQL.
        reset(amap);
        when(amap.get(eq("/v5/direction/driving"), anyMap()))
                .thenThrow(new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE));
        assertEquals(first, mapResponse());
        long batch = data(send(HttpMethod.POST, "/planning-jobs/" + jobId + "/adopt", null, 200)).path("batchId").asLong();
        assertTrue(batch > 0);
        verifyNoInteractions(amap);

        var adoptedMap = JSON.readTree(jdbc.queryForObject("SELECT map_snapshot FROM routes WHERE batch_id=?", String.class, batch));
        assertEquals(first.path("routes").get(0).path("segments"), adoptedMap.path("segments"));
        assertEquals(first.path("routes").get(0).path("stops"), adoptedMap.path("stops"));

        var detailBefore = data(send(HttpMethod.GET, "/dispatch-batches/" + batch, null, 200));
        var mapBefore = data(send(HttpMethod.GET, "/dispatch-batches/" + batch + "/map-data", null, 200));
        send(HttpMethod.DELETE, "/planning-jobs/" + jobId, null, 204);
        assertNull(jobs.findJobById(jobId));
        assertNull(jobs.findMapSnapshot(jobId));
        assertEquals(detailBefore, data(send(HttpMethod.GET, "/dispatch-batches/" + batch, null, 200)));
        assertEquals(mapBefore, data(send(HttpMethod.GET, "/dispatch-batches/" + batch + "/map-data", null, 200)));
        verifyNoInteractions(amap);
    }

    @Test
    void failedGenerationLeavesSnapshotEmptyAndNextAttemptCanSucceed() throws Exception {
        when(amap.get(eq("/v5/direction/driving"), anyMap()))
                .thenThrow(new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE));
        error(HttpMethod.GET, mapPath(), null, 503, "PLANNING_ROAD_DATA_UNAVAILABLE");
        assertNull(storedMap());
        when(amap.get(eq("/v5/direction/driving"), anyMap())).thenReturn(ROAD_RESPONSE);
        assertEquals(1, mapResponse().path("routes").size());
        assertNotNull(storedMap());
        verify(amap, times(3)).get(eq("/v5/direction/driving"), anyMap());
    }

    @Test
    void cachedMapStillRequiresWarehouseAndRoleAuthorization() throws Exception {
        mapResponse();
        clearInvocations(amap);
        long other = warehouse("Other map warehouse", "Other map address").path("id").asLong();
        user("other_map_dispatcher", "13800000002", "dispatcher", other);
        call(login("other_map_dispatcher", "123456"), HttpMethod.GET, mapPath(), null, 403);
        call(login("map_driver", "123456"), HttpMethod.GET, mapPath(), null, 403);
        verifyNoInteractions(amap);
    }

    @Test
    void mapSnapshotCannotBeOverwritten() throws Exception {
        var first = mapResponse();
        String stored = storedMap();
        assertEquals(0, jobs.saveMapSnapshotIfAbsent(jobId, "{\"routes\":[]}"));
        assertEquals(stored, storedMap());
        assertEquals(first, mapResponse());
        verify(amap, times(2)).get(eq("/v5/direction/driving"), anyMap());
    }

    private JsonNode mapResponse() throws Exception {
        return data(send(HttpMethod.GET, mapPath(), null, 200));
    }

    private String mapPath() { return "/planning-jobs/" + jobId + "/map-data"; }

    private String storedMap() {
        return jdbc.queryForObject("SELECT map_snapshot FROM planning_job_results WHERE job_id=?", String.class, jobId);
    }
}
