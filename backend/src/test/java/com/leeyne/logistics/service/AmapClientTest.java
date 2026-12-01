package com.leeyne.logistics.service;

import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AmapClientTest {
    private static final String PATH = "/v3/distance";
    private static final Map<String, String> PARAMETERS = Map.of(
            "origins", "119.2,26.0", "destination", "119.3,26.1", "type", "1");
    private static final String SUCCESS = """
            {"status":"1","infocode":"10000","results":[
              {"origin_id":"1","distance":"1500","duration":"300"}
            ]}
            """;
    private static final String LIMITED = """
            {"status":"0","infocode":"10021","info":"CUQPS_HAS_EXCEEDED_THE_LIMIT"}
            """;

    private AmapClient client;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://restapi.amap.com");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AmapClient("test-key", new ObjectMapper());
        ReflectionTestUtils.setField(client, "client", builder.build());
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void sameRequestUsesCachedResponse() {
        expectResponse(SUCCESS);
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, new HashMap<>(PARAMETERS)));
    }

    @Test
    void differentParametersDoNotShareCacheEntries() {
        expectResponse(SUCCESS);
        expectResponse(SUCCESS);
        var different = new HashMap<>(PARAMETERS);
        different.put("destination", "119.4,26.2");
        client.get(PATH, PARAMETERS);
        client.get(PATH, different);
        client.get(PATH, PARAMETERS);
    }

    @Test
    void cacheKeyKeepsAnImmutableCopyOfCallerParameters() {
        expectResponse(SUCCESS);
        var mutable = new HashMap<>(PARAMETERS);
        client.get(PATH, mutable);
        mutable.put("destination", "changed");
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
    }

    @Test
    void expiredEntryIsFetchedAgain() throws Exception {
        expectResponse(SUCCESS);
        expectResponse(SUCCESS);
        client.get(PATH, PARAMETERS);
        Map<Object, Object> entries = cache();
        Object key = entries.keySet().iterator().next();
        var constructor = entries.get(key).getClass().getDeclaredConstructor(String.class, long.class);
        constructor.setAccessible(true);
        entries.put(key, constructor.newInstance("expired", System.nanoTime() - Duration.ofMinutes(6).toNanos()));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
        assertEquals(1, entries.size());
    }

    @Test
    void cacheEvictsOldestEntryAtCapacity() throws Exception {
        expectResponse(SUCCESS);
        expectResponse(SUCCESS);
        client.get(PATH, PARAMETERS);
        Map<Object, Object> entries = cache();
        Object oldest = entries.keySet().iterator().next();
        Object entry = entries.get(oldest);
        var constructor = oldest.getClass().getDeclaredConstructor(String.class, Map.class);
        constructor.setAccessible(true);
        for (int index = 1; index < 1000; index++) {
            entries.put(constructor.newInstance(PATH, Map.of("test", String.valueOf(index))), entry);
        }
        client.get(PATH, Map.of("origins", "119.5,26.3", "destination", "119.6,26.4", "type", "1"));
        assertEquals(1000, entries.size());
        assertFalse(entries.containsKey(oldest));
    }

    @Test
    void rateLimitedRequestsRetryWithSpacingThenCacheSuccess() {
        List<Long> sentAt = new ArrayList<>();
        for (String response : List.of(LIMITED, LIMITED, SUCCESS)) {
            server.expect(queryParam("key", "test-key"))
                    .andExpect(request -> sentAt.add(System.nanoTime()))
                    .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        }
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
        assertEquals(3, sentAt.size());
        for (int index = 1; index < sentAt.size(); index++) {
            assertTrue(sentAt.get(index) - sentAt.get(index - 1) >= Duration.ofMillis(1200).toNanos(),
                    "Every retry must respect the shared request interval");
        }
    }

    @Test
    void rateLimitingStopsAfterThreeRequestsAndDoesNotCacheFailure() {
        expectResponse(LIMITED);
        expectResponse(LIMITED);
        expectResponse(LIMITED);
        expectResponse(SUCCESS);
        assertRoadDataFailure(() -> client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
    }

    @Test
    void invalidParametersAreNotRetriedOrCached() {
        expectResponse("""
                {"status":"0","infocode":"20000","info":"INVALID_PARAMS"}
                """);
        expectResponse(SUCCESS);
        assertRoadDataFailure(() -> client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
    }

    @Test
    void partialBatchFailureIsNotCached() {
        String partialFailure = """
                {"status":"1","results":[{"origin_id":"1","code":"1","info":"no road"}]}
                """;
        expectResponse(partialFailure);
        expectResponse(SUCCESS);
        assertEquals(partialFailure, client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
    }

    @Test
    void malformedJsonIsNotCached() {
        expectResponse("{invalid");
        expectResponse(SUCCESS);
        assertRoadDataFailure(() -> client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
    }

    @Test
    void httpFailureIsNotCached() {
        server.expect(queryParam("key", "test-key")).andRespond(withServerError());
        expectResponse(SUCCESS);
        assertRoadDataFailure(() -> client.get(PATH, PARAMETERS));
        assertEquals(SUCCESS, client.get(PATH, PARAMETERS));
    }

    @Test
    void concurrentIdenticalRequestsOnlyFetchOnce() throws Exception {
        expectResponse(SUCCESS);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<java.util.concurrent.Future<String>> requests = new ArrayList<>();
            for (int index = 0; index < 4; index++) {
                requests.add(executor.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return client.get(PATH, PARAMETERS);
                }));
            }
            start.countDown();
            for (var request : requests) assertEquals(SUCCESS, request.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void interruptedWaitRestoresInterruptFlagAndDoesNotSendRequest() {
        ReflectionTestUtils.setField(client, "lastRequestFinishedAt", System.nanoTime());
        Thread.currentThread().interrupt();
        try {
            assertRoadDataFailure(() -> client.get(PATH, PARAMETERS));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    private void expectResponse(String response) {
        server.expect(queryParam("key", "test-key"))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
    }

    private static void assertRoadDataFailure(Runnable action) {
        var error = assertThrows(BusinessException.class, action::run);
        assertEquals(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE, error.getCode());
    }

    @SuppressWarnings("unchecked")
    private Map<Object, Object> cache() {
        return (Map<Object, Object>) ReflectionTestUtils.getField(client, "cache");
    }
}
