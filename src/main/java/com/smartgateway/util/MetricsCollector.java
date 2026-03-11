package com.smartgateway.util;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class MetricsCollector {

    private final MeterRegistry meterRegistry;

    public void incrementRequestCounter(String routeId, String method, int statusCode) {
        Counter.builder("gateway.requests.total")
                .tag("route", routeId)
                .tag("method", method)
                .tag("status", String.valueOf(statusCode))
                .register(meterRegistry)
                .increment();
    }

    public void recordResponseTime(String routeId, String method, long durationMs) {
        Timer.builder("gateway.response.time")
                .tag("route", routeId)
                .tag("method", method)
                .register(meterRegistry)
                .record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void incrementErrorCounter(String routeId, String errorType) {
        Counter.builder("gateway.errors.total")
                .tag("route", routeId)
                .tag("error_type", errorType)
                .register(meterRegistry)
                .increment();
    }

    public void recordCircuitBreakerState(String routeId, String state) {
        Counter.builder("gateway.circuit_breaker.state_changes")
                .tag("route", routeId)
                .tag("state", state)
                .register(meterRegistry)
                .increment();
    }

    public void recordCacheHit(String routeId, boolean hit) {
        Counter.builder("gateway.cache." + (hit ? "hits" : "misses"))
                .tag("route", routeId)
                .register(meterRegistry)
                .increment();
    }
}
