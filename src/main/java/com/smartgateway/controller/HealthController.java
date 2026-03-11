package com.smartgateway.controller;

import com.smartgateway.service.RouteManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/gateway/health")
@RequiredArgsConstructor
@Tag(name = "Health & Status", description = "Gateway health and status endpoints")
public class HealthController {

    private final ReactiveRedisTemplate<String, Object> redisTemplate;
    private final RouteManagementService routeManagementService;

    @GetMapping("/status")
    @Operation(summary = "Get gateway status overview")
    public Mono<Map<String, Object>> getStatus() {
        return Mono.zip(
                checkRedis(),
                routeManagementService.getRouteCount()
        ).map(tuple -> {
            Map<String, Object> status = new HashMap<>();
            status.put("gateway", "UP");
            status.put("redis", tuple.getT1() ? "UP" : "DOWN");
            status.put("activeRoutes", tuple.getT2());
            status.put("timestamp", Instant.now().toString());
            status.put("version", "1.0.0");
            return status;
        }).onErrorResume(e -> {
            Map<String, Object> errorStatus = new HashMap<>();
            errorStatus.put("gateway", "DEGRADED");
            errorStatus.put("error", e.getMessage());
            errorStatus.put("timestamp", Instant.now().toString());
            return Mono.just(errorStatus);
        });
    }

    private Mono<Boolean> checkRedis() {
        return redisTemplate.getConnectionFactory()
                .getReactiveConnection()
                .ping()
                .map(pong -> "PONG".equals(pong))
                .onErrorReturn(false);
    }
}
