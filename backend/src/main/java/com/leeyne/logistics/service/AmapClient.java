package com.leeyne.logistics.service;

import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class AmapClient {
    private static final long REQUEST_INTERVAL_NANOS = 1_200_000_000L;
    private Long lastRequestFinishedAt;

    private final String key;
    private final RestClient client;
    private final ObjectMapper objectMapper;
    private static final long CACHE_TTL_NANOS = Duration.ofMinutes(5).toNanos();
    private static final int MAX_CACHE_ENTRIES = 1_000;

    private record CacheKey(String path, Map<String, String> parameters) {}
    private record CacheEntry(String response, long storedAt) {}

    private final LinkedHashMap<CacheKey, CacheEntry> cache = new LinkedHashMap<>();

    public AmapClient(@Value("${app.planning.amap.key:}") String key, ObjectMapper objectMapper) {
        this.key = key;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3_000);
        requestFactory.setReadTimeout(5_000);
        this.client = RestClient.builder()
                .baseUrl("https://restapi.amap.com")
                .requestFactory(requestFactory)
                .build();
    }

    private void awaitRequestSlot() {
        while (lastRequestFinishedAt != null) {
            long elapsedNanos = System.nanoTime() - lastRequestFinishedAt;
            long waitNanos = REQUEST_INTERVAL_NANOS - elapsedNanos;

            if (waitNanos <= 0) return;

            try {
                Thread.sleep(Duration.ofNanos(waitNanos));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
            }
        }
    }

    public synchronized String get(String path, Map<String, String> parameters) {
        if (key.isBlank()) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        CacheKey cacheKey = new CacheKey(path, Map.copyOf(parameters));
        CacheEntry cachedResponse = cache.get(cacheKey);

        if (cachedResponse != null) {
            if (System.nanoTime() - cachedResponse.storedAt() < CACHE_TTL_NANOS) {
                return cachedResponse.response();
            }
            cache.remove(cacheKey);
        }

        for (int attempt = 0; attempt < 3; attempt++) {
            awaitRequestSlot();

            try {
                String responseJson = client.get()
                        .uri(builder -> {
                            builder.path(path);
                            cacheKey.parameters().forEach((name, value) -> builder.queryParam(name, value));
                            return builder.queryParam("key", key).build();
                        })
                        .retrieve()
                        .body(String.class);

                if (responseJson == null || responseJson.isBlank()) {
                    throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                }

                JsonNode responseBody = objectMapper.readTree(responseJson);
                if ("1".equals(responseBody.path("status").asText())) {
                    boolean canCacheResponse = true;

                    // 批量距离查询可能整体成功，但其中某条路段失败。
                    if (responseBody.has("results")) {
                        JsonNode distanceResults = responseBody.path("results");
                        canCacheResponse = distanceResults.isArray() && !distanceResults.isEmpty();

                        for (JsonNode distanceResult : distanceResults) {
                            if (distanceResult.hasNonNull("code")) {
                                canCacheResponse = false;
                                break;
                            }
                        }
                    }

                    if (canCacheResponse) {
                        if (cache.size() >= MAX_CACHE_ENTRIES) {
                            cache.remove(cache.keySet().iterator().next());
                        }
                        cache.put(cacheKey, new CacheEntry(responseJson, System.nanoTime()));
                    }
                    return responseJson;
                }

                String infoCode = responseBody.path("infocode").asText();
                if (!"10021".equals(infoCode)) {
                    throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                }
            } catch (RestClientException | JacksonException e) {
                throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
            } finally {
                lastRequestFinishedAt = System.nanoTime();
            }
        }

        throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
    }
}