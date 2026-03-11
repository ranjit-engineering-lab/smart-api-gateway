package com.smartgateway.analyzer;

import com.smartgateway.model.TrafficRecord;
import com.smartgateway.util.PathNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class TrafficPatternAnalyzer {

    private final PathNormalizer pathNormalizer;

    public Map<String, Object> analyzePatterns(List<TrafficRecord> records) {
        Map<String, Object> analysis = new LinkedHashMap<>();

        analysis.put("requestFrequency", analyzeRequestFrequency(records));
        analysis.put("errorPatterns", analyzeErrorPatterns(records));
        analysis.put("responseTimeDistribution", analyzeResponseTimes(records));
        analysis.put("topClients", analyzeTopClients(records));
        analysis.put("endpointPopularity", analyzeEndpointPopularity(records));
        analysis.put("anomalies", detectAnomalies(records));

        return analysis;
    }

    private Map<String, Long> analyzeRequestFrequency(List<TrafficRecord> records) {
        return records.stream()
                .filter(r -> r.getPath() != null)
                .collect(Collectors.groupingBy(
                        r -> pathNormalizer.normalize(r.getPath()),
                        Collectors.counting()
                ));
    }

    private Map<String, Object> analyzeErrorPatterns(List<TrafficRecord> records) {
        Map<String, Object> patterns = new LinkedHashMap<>();

        Map<Integer, Long> errorsByStatus = records.stream()
                .filter(r -> r.getStatusCode() >= 400)
                .collect(Collectors.groupingBy(TrafficRecord::getStatusCode, Collectors.counting()));
        patterns.put("errorsByStatus", errorsByStatus);

        Map<String, Long> errorsByPath = records.stream()
                .filter(r -> r.getStatusCode() >= 400 && r.getPath() != null)
                .collect(Collectors.groupingBy(
                        r -> pathNormalizer.normalize(r.getPath()),
                        Collectors.counting()
                ));
        patterns.put("errorsByPath", errorsByPath);

        double overallErrorRate = records.isEmpty() ? 0 :
                (double) records.stream().filter(r -> r.getStatusCode() >= 400).count() / records.size() * 100;
        patterns.put("overallErrorRate", overallErrorRate);

        return patterns;
    }

    private Map<String, Object> analyzeResponseTimes(List<TrafficRecord> records) {
        Map<String, Object> distribution = new LinkedHashMap<>();

        if (records.isEmpty()) return distribution;

        List<Long> sortedTimes = records.stream()
                .map(TrafficRecord::getDurationMs)
                .sorted()
                .collect(Collectors.toList());

        distribution.put("min", sortedTimes.get(0));
        distribution.put("max", sortedTimes.get(sortedTimes.size() - 1));
        distribution.put("avg", sortedTimes.stream().mapToLong(Long::longValue).average().orElse(0));
        distribution.put("p50", getPercentile(sortedTimes, 50));
        distribution.put("p75", getPercentile(sortedTimes, 75));
        distribution.put("p95", getPercentile(sortedTimes, 95));
        distribution.put("p99", getPercentile(sortedTimes, 99));

        // Bucket distribution
        Map<String, Long> buckets = new LinkedHashMap<>();
        buckets.put("0-100ms", sortedTimes.stream().filter(t -> t <= 100).count());
        buckets.put("100-500ms", sortedTimes.stream().filter(t -> t > 100 && t <= 500).count());
        buckets.put("500ms-1s", sortedTimes.stream().filter(t -> t > 500 && t <= 1000).count());
        buckets.put("1s-5s", sortedTimes.stream().filter(t -> t > 1000 && t <= 5000).count());
        buckets.put(">5s", sortedTimes.stream().filter(t -> t > 5000).count());
        distribution.put("buckets", buckets);

        return distribution;
    }

    private List<Map<String, Object>> analyzeTopClients(List<TrafficRecord> records) {
        return records.stream()
                .filter(r -> r.getClientIp() != null)
                .collect(Collectors.groupingBy(TrafficRecord::getClientIp, Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(10)
                .map(entry -> {
                    Map<String, Object> client = new LinkedHashMap<>();
                    client.put("ip", entry.getKey());
                    client.put("requests", entry.getValue());
                    return client;
                })
                .collect(Collectors.toList());
    }

    private List<Map<String, Object>> analyzeEndpointPopularity(List<TrafficRecord> records) {
        return records.stream()
                .filter(r -> r.getPath() != null && r.getMethod() != null)
                .collect(Collectors.groupingBy(
                        r -> r.getMethod() + " " + pathNormalizer.normalize(r.getPath()),
                        Collectors.counting()
                ))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(20)
                .map(entry -> {
                    String[] parts = entry.getKey().split(" ", 2);
                    Map<String, Object> endpoint = new LinkedHashMap<>();
                    endpoint.put("method", parts[0]);
                    endpoint.put("path", parts.length > 1 ? parts[1] : "");
                    endpoint.put("requests", entry.getValue());
                    return endpoint;
                })
                .collect(Collectors.toList());
    }

    private List<String> detectAnomalies(List<TrafficRecord> records) {
        List<String> anomalies = new ArrayList<>();

        if (records.isEmpty()) return anomalies;

        double errorRate = (double) records.stream().filter(r -> r.getStatusCode() >= 500).count()
                / records.size() * 100;
        if (errorRate > 10) {
            anomalies.add(String.format("High 5xx error rate: %.1f%%", errorRate));
        }

        List<Long> times = records.stream()
                .map(TrafficRecord::getDurationMs)
                .sorted()
                .collect(Collectors.toList());
        double p99 = getPercentile(times, 99);
        double avg = times.stream().mapToLong(Long::longValue).average().orElse(0);
        if (p99 > avg * 10 && p99 > 5000) {
            anomalies.add(String.format("Severe latency outliers: P99=%.0fms vs Avg=%.0fms", p99, avg));
        }

        Map<String, Long> clientCounts = records.stream()
                .filter(r -> r.getClientIp() != null)
                .collect(Collectors.groupingBy(TrafficRecord::getClientIp, Collectors.counting()));
        clientCounts.forEach((ip, count) -> {
            double clientShare = (double) count / records.size() * 100;
            if (clientShare > 20) {
                anomalies.add(String.format("Single client %s accounts for %.1f%% of traffic", ip, clientShare));
            }
        });

        return anomalies;
    }

    private double getPercentile(List<Long> sorted, int percentile) {
        if (sorted.isEmpty()) return 0;
        int index = (int) Math.ceil(percentile / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }
}
