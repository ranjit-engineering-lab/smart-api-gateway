package com.smartgateway.controller;

import com.smartgateway.analyzer.TrafficPatternAnalyzer;
import com.smartgateway.service.TrafficCaptureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

@RestController
@RequestMapping("/gateway/analysis")
@RequiredArgsConstructor
@Tag(name = "Traffic Analysis", description = "Deep traffic pattern analysis endpoints")
public class TrafficAnalysisController {

    private final TrafficCaptureService trafficCaptureService;
    private final TrafficPatternAnalyzer trafficPatternAnalyzer;

    @GetMapping("/patterns")
    @Operation(summary = "Analyze traffic patterns across all routes")
    public Mono<Map<String, Object>> analyzeAllPatterns(
            @RequestParam(defaultValue = "1000") int sampleSize) {
        return trafficCaptureService.getAllRecentRecords(sampleSize)
                .collectList()
                .map(trafficPatternAnalyzer::analyzePatterns);
    }

    @GetMapping("/patterns/{routeId}")
    @Operation(summary = "Analyze traffic patterns for a specific route")
    public Mono<Map<String, Object>> analyzeRoutePatterns(
            @PathVariable String routeId,
            @RequestParam(defaultValue = "1000") int sampleSize) {
        return trafficCaptureService.getRecentRecords(routeId, sampleSize)
                .collectList()
                .map(trafficPatternAnalyzer::analyzePatterns);
    }
}
