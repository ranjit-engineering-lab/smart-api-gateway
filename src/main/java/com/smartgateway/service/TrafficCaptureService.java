package com.smartgateway.service;

import com.smartgateway.model.TrafficMetrics;
import com.smartgateway.model.TrafficRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TrafficCaptureService {

    private static final String TRAFFIC_KEY_PREFIX = "traffic:records:";
    private static final String METRICS_KEY_PREFIX = "traffic:metrics:";
    private static final String COUNTER_KEY_PREFIX = "traffic:counter:";
    private static final Duration RECORD_TTL = Duration.ofHours(24);
    private static final Duration METRICS_TTL = Duration.ofHours(2);

    private final ReactiveRedisTemplate<String, Object> redisTemplate;

    public Mono<Void> captureTraffic(TrafficRecord record) {
        String key = TRAFFIC_KEY_PREFIX + record.getRouteId() + ":" + record.getId();
        return redisTemplate.opsForValue()
                .set(key, record, RECORD_TTL)
                .then(updateMetrics(record))
                .then();
    }

    public Mono<Void> recordBasicMetrics(String routeId, String method, String path,
                                          int statusCode, long durationMs) {
        TrafficRecord basic = TrafficRecord.builder()
                .id(UUID.randomUUID().toString())
                .routeId(routeId)
                .method(method)
                .path(path)
                .statusCode(statusCode)
                .durationMs(durationMs)
                .timestamp(Instant.now())
                .sampled(false)
                .build();
        return updateMetrics(basic).then();
    }

    private Mono<Void> updateMetrics(TrafficRecord record) {
        String counterKey = COUNTER_KEY_PREFIX + record.getRouteId() + ":" + record.getMethod();
        String durationKey = METRICS_KEY_PREFIX + record.getRouteId() + ":durations";
        String statusKey = METRICS_KEY_PREFIX + record.getRouteId() + ":status:" + record.getStatusCode();

        return redisTemplate.opsForValue().increment(counterKey)
                .then(redisTemplate.expire(counterKey, METRICS_TTL))
                .then(redisTemplate.opsForList().rightPush(durationKey, String.valueOf(record.getDurationMs())))
                .then(redisTemplate.expire(durationKey, METRICS_TTL))
                .then(redisTemplate.opsForValue().increment(statusKey))
                .then(redisTemplate.expire(statusKey, METRICS_TTL))
                .then();
    }

    public Flux<TrafficRecord> getRecentRecords(String routeId, int limit) {
        String pattern = TRAFFIC_KEY_PREFIX + routeId + ":*";
        return redisTemplate.keys(pattern)
                .take(limit)
                .flatMap(key -> redisTemplate.opsForValue().get(key))
                .filter(obj -> obj instanceof TrafficRecord)
                .cast(TrafficRecord.class)
                .sort(Comparator.comparing(TrafficRecord::getTimestamp).reversed());
    }

    public Flux<TrafficRecord> getAllRecentRecords(int limit) {
        String pattern = TRAFFIC_KEY_PREFIX + "*";
        return redisTemplate.keys(pattern)
                .take(limit)
                .flatMap(key -> redisTemplate.opsForValue().get(key))
                .filter(obj -> obj instanceof TrafficRecord)
                .cast(TrafficRecord.class)
                .sort(Comparator.comparing(TrafficRecord::getTimestamp).reversed());
    }

    public Mono<TrafficMetrics> computeMetrics(String routeId, Instant windowStart, Instant windowEnd) {
        return getRecentRecords(routeId, 10000)
                .filter(r -> r.getTimestamp().isAfter(windowStart) && r.getTimestamp().isBefore(windowEnd))
                .collectList()
                .map(records -> buildMetrics(routeId, records, windowStart, windowEnd));
    }

    private TrafficMetrics buildMetrics(String routeId, List<TrafficRecord> records,
                                         Instant windowStart, Instant windowEnd) {
        if (records.isEmpty()) {
            return TrafficMetrics.builder()
                    .routeId(routeId)
                    .totalRequests(0)
                    .windowStart(windowStart)
                    .windowEnd(windowEnd)
                    .build();
        }

        long total = records.size();
        long failed = records.stream().filter(r -> r.getStatusCode() >= 400).count();
        double errorRate = total > 0 ? (double) failed / total * 100 : 0;

        List<Long> durations = records.stream()
                .map(TrafficRecord::getDurationMs)
                .sorted()
                .collect(Collectors.toList());

        double avg = durations.stream().mapToLong(Long::longValue).average().orElse(0);
        double p50 = getPercentile(durations, 50);
        double p95 = getPercentile(durations, 95);
        double p99 = getPercentile(durations, 99);
        double max = durations.isEmpty() ? 0 : durations.get(durations.size() - 1);

        Map<Integer, Long> statusDistribution = records.stream()
                .collect(Collectors.groupingBy(TrafficRecord::getStatusCode, Collectors.counting()));

        Map<String, Long> clientIpDistribution = records.stream()
                .filter(r -> r.getClientIp() != null)
                .collect(Collectors.groupingBy(TrafficRecord::getClientIp, Collectors.counting()));

        long windowSeconds = windowEnd.getEpochSecond() - windowStart.getEpochSecond();
        double rps = windowSeconds > 0 ? (double) total / windowSeconds : 0;

        String firstPath = records.stream().findFirst().map(TrafficRecord::getPath).orElse("");
        String firstMethod = records.stream().findFirst().map(TrafficRecord::getMethod).orElse("");

        return TrafficMetrics.builder()
                .routeId(routeId)
                .path(firstPath)
                .method(firstMethod)
                .totalRequests(total)
                .successfulRequests(total - failed)
                .failedRequests(failed)
                .errorRate(errorRate)
                .avgResponseTimeMs(avg)
                .p50ResponseTimeMs(p50)
                .p95ResponseTimeMs(p95)
                .p99ResponseTimeMs(p99)
                .maxResponseTimeMs(max)
                .requestsPerSecond(rps)
                .statusCodeDistribution(statusDistribution)
                .clientIpDistribution(clientIpDistribution)
                .windowStart(windowStart)
                .windowEnd(windowEnd)
                .build();
    }

    private double getPercentile(List<Long> sortedValues, int percentile) {
        if (sortedValues.isEmpty()) return 0;
        int index = (int) Math.ceil(percentile / 100.0 * sortedValues.size()) - 1;
        return sortedValues.get(Math.max(0, Math.min(index, sortedValues.size() - 1)));
    }
}
