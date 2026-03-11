package com.smartgateway.service;

import com.smartgateway.model.RouteConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RouteManagementService {

    private static final String ROUTE_KEY_PREFIX = "routes:config:";
    private static final Duration ROUTE_TTL = Duration.ofDays(365);

    private final ReactiveRedisTemplate<String, Object> redisTemplate;
    private final RouteLocator routeLocator;
    private final ApplicationEventPublisher eventPublisher;

    public Flux<RouteConfig> getAllRoutes() {
        return redisTemplate.keys(ROUTE_KEY_PREFIX + "*")
                .flatMap(key -> redisTemplate.opsForValue().get(key))
                .filter(obj -> obj instanceof RouteConfig)
                .cast(RouteConfig.class);
    }

    public Mono<RouteConfig> getRoute(String routeId) {
        return redisTemplate.opsForValue()
                .get(ROUTE_KEY_PREFIX + routeId)
                .filter(obj -> obj instanceof RouteConfig)
                .cast(RouteConfig.class);
    }

    public Mono<RouteConfig> createRoute(RouteConfig routeConfig) {
        if (routeConfig.getId() == null) {
            routeConfig.setId(UUID.randomUUID().toString());
        }
        routeConfig.setCreatedAt(Instant.now());
        routeConfig.setUpdatedAt(Instant.now());
        routeConfig.setActive(true);

        String key = ROUTE_KEY_PREFIX + routeConfig.getId();
        return redisTemplate.opsForValue()
                .set(key, routeConfig, ROUTE_TTL)
                .doOnSuccess(result -> refreshRoutes())
                .thenReturn(routeConfig);
    }

    public Mono<RouteConfig> updateRoute(String routeId, RouteConfig routeConfig) {
        return getRoute(routeId)
                .flatMap(existing -> {
                    routeConfig.setId(routeId);
                    routeConfig.setCreatedAt(existing.getCreatedAt());
                    routeConfig.setUpdatedAt(Instant.now());

                    String key = ROUTE_KEY_PREFIX + routeId;
                    return redisTemplate.opsForValue()
                            .set(key, routeConfig, ROUTE_TTL)
                            .doOnSuccess(result -> refreshRoutes())
                            .thenReturn(routeConfig);
                });
    }

    public Mono<Boolean> deleteRoute(String routeId) {
        return redisTemplate.delete(ROUTE_KEY_PREFIX + routeId)
                .doOnSuccess(result -> refreshRoutes())
                .map(count -> count > 0);
    }

    public Mono<RouteConfig> toggleRoute(String routeId, boolean active) {
        return getRoute(routeId)
                .flatMap(route -> {
                    route.setActive(active);
                    route.setUpdatedAt(Instant.now());
                    return redisTemplate.opsForValue()
                            .set(ROUTE_KEY_PREFIX + routeId, route, ROUTE_TTL)
                            .doOnSuccess(result -> refreshRoutes())
                            .thenReturn(route);
                });
    }

    private void refreshRoutes() {
        try {
            eventPublisher.publishEvent(new RefreshRoutesEvent(this));
            log.info("Routes refreshed successfully");
        } catch (Exception e) {
            log.error("Failed to refresh routes: {}", e.getMessage());
        }
    }

    public Mono<Long> getRouteCount() {
        return redisTemplate.keys(ROUTE_KEY_PREFIX + "*").count();
    }
}
