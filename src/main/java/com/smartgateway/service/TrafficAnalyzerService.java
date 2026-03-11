package com.smartgateway.service;

import com.smartgateway.config.GatewayProperties;
import com.smartgateway.model.OptimizationSuggestion;
import com.smartgateway.model.TrafficMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TrafficAnalyzerService {

    private static final String SUGGESTION_KEY_PREFIX = "suggestions:";
    private static final String METRICS_HISTORY_PREFIX = "metrics:history:";
    private static final Duration SUGGESTION_TTL = Duration.ofDays(7);

    private final TrafficCaptureService trafficCaptureService;
    private final OpenAiService openAiService;
    private final ReactiveRedisTemplate<String, Object> redisTemplate;
    private final GatewayProperties gatewayProperties;

    @Scheduled(cron = "${gateway.analysis.schedule:0 0 * * * *}")
    public void scheduledAnalysis() {
        log.info("Starting scheduled traffic analysis");
        runAnalysis()
                .subscribe(
                        count -> log.info("Analysis complete. Generated {} suggestions", count),
                        error -> log.error("Analysis failed: {}", error.getMessage())
                );
    }

    public Mono<Integer> runAnalysis() {
        Instant windowEnd = Instant.now();
        Instant windowStart = windowEnd.minus(
                Duration.ofHours(gatewayProperties.getAnalysis().getWindowHours()));

        return collectRouteIds()
                .flatMap(routeId -> trafficCaptureService.computeMetrics(routeId, windowStart, windowEnd))
                .filter(metrics -> metrics.getTotalRequests() >=
                        gatewayProperties.getAnalysis().getMinRequestsThreshold())
                .collectList()
                .flatMap(metricsList -> {
                    if (metricsList.isEmpty()) {
                        log.info("No routes with enough traffic to analyze");
                        return Mono.just(0);
                    }
                    return openAiService.analyzeTrafficAndSuggest(metricsList)
                            .flatMap(suggestions -> storeSuggestions(suggestions)
                                    .thenReturn(suggestions.size()));
                });
    }

    private Flux<String> collectRouteIds() {
        return redisTemplate.keys("traffic:records:*")
                .map(key -> key.replace("traffic:records:", "").split(":")[0])
                .distinct();
    }

    private Mono<Void> storeSuggestions(List<OptimizationSuggestion> suggestions) {
        return Flux.fromIterable(suggestions)
                .flatMap(suggestion -> {
                    String key = SUGGESTION_KEY_PREFIX + suggestion.getRouteId() + ":" + suggestion.getId();
                    return redisTemplate.opsForValue().set(key, suggestion, SUGGESTION_TTL);
                })
                .then();
    }

    public Flux<OptimizationSuggestion> getSuggestions(String routeId) {
        String pattern = SUGGESTION_KEY_PREFIX + (routeId != null ? routeId : "*") + ":*";
        return redisTemplate.keys(pattern)
                .flatMap(key -> redisTemplate.opsForValue().get(key))
                .filter(obj -> obj instanceof OptimizationSuggestion)
                .cast(OptimizationSuggestion.class)
                .sort((a, b) -> {
                    if (a.getPriority() == b.getPriority()) return 0;
                    return a.getPriority().ordinal() - b.getPriority().ordinal();
                });
    }

    public Flux<OptimizationSuggestion> getAllSuggestions() {
        return getSuggestions(null);
    }

    public Mono<Boolean> acknowledgeSuggestion(String suggestionId) {
        return redisTemplate.keys(SUGGESTION_KEY_PREFIX + "*:" + suggestionId)
                .next()
                .flatMap(key -> redisTemplate.opsForValue().get(key))
                .filter(obj -> obj instanceof OptimizationSuggestion)
                .cast(OptimizationSuggestion.class)
                .flatMap(suggestion -> {
                    suggestion.setAcknowledged(true);
                    String key = SUGGESTION_KEY_PREFIX + suggestion.getRouteId() + ":" + suggestion.getId();
                    return redisTemplate.opsForValue().set(key, suggestion, SUGGESTION_TTL);
                })
                .defaultIfEmpty(false);
    }

    public Mono<List<TrafficMetrics>> getCurrentMetrics() {
        Instant windowEnd = Instant.now();
        Instant windowStart = windowEnd.minus(Duration.ofHours(1));

        return collectRouteIds()
                .flatMap(routeId -> trafficCaptureService.computeMetrics(routeId, windowStart, windowEnd))
                .collectList();
    }
}
