package com.smartgateway.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrafficMetrics {

    private String routeId;
    private String path;
    private String method;
    private long totalRequests;
    private long successfulRequests;
    private long failedRequests;
    private double errorRate;
    private double avgResponseTimeMs;
    private double p50ResponseTimeMs;
    private double p95ResponseTimeMs;
    private double p99ResponseTimeMs;
    private double maxResponseTimeMs;
    private double requestsPerSecond;
    private Map<Integer, Long> statusCodeDistribution;
    private Map<String, Long> clientIpDistribution;
    private Instant windowStart;
    private Instant windowEnd;
}
