package com.smartgateway.controller;

import com.smartgateway.model.OptimizationSuggestion;
import com.smartgateway.model.RouteConfig;
import com.smartgateway.model.TrafficMetrics;
import com.smartgateway.model.TrafficRecord;
import com.smartgateway.service.RouteManagementService;
import com.smartgateway.service.TrafficAnalyzerService;
import com.smartgateway.service.TrafficCaptureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/gateway")
@RequiredArgsConstructor
@Tag(name = "Gateway Management", description = "APIs for managing the SmartAPI Gateway")
public class GatewayManagementController {

    private final RouteManagementService routeManagementService;
    private final TrafficAnalyzerService trafficAnalyzerService;
    private final TrafficCaptureService trafficCaptureService;

    @GetMapping("/routes")
    @Operation(summary = "List all routes", description = "Returns all configured gateway routes")
    public Flux<RouteConfig> getAllRoutes() {
        return routeManagementService.getAllRoutes();
    }

    @GetMapping("/routes/{routeId}")
    @Operation(summary = "Get a specific route")
    public Mono<ResponseEntity<RouteConfig>> getRoute(@PathVariable String routeId) {
        return routeManagementService.getRoute(routeId)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    @PostMapping("/routes")
    @Operation(summary = "Create a new route")
    public Mono<ResponseEntity<RouteConfig>> createRoute(@RequestBody RouteConfig routeConfig) {
        return routeManagementService.createRoute(routeConfig)
                .map(route -> ResponseEntity.status(201).body(route));
    }

    @PutMapping("/routes/{routeId}")
    @Operation(summary = "Update an existing route")
    public Mono<ResponseEntity<RouteConfig>> updateRoute(@PathVariable String routeId,
                                                          @RequestBody RouteConfig routeConfig) {
        return routeManagementService.updateRoute(routeId, routeConfig)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/routes/{routeId}")
    @Operation(summary = "Delete a route")
    public Mono<ResponseEntity<Void>> deleteRoute(@PathVariable String routeId) {
        return routeManagementService.deleteRoute(routeId)
                .map(deleted -> deleted
                        ? ResponseEntity.<Void>noContent().build()
                        : ResponseEntity.<Void>notFound().build());
    }

    @PatchMapping("/routes/{routeId}/toggle")
    @Operation(summary = "Toggle route active status")
    public Mono<ResponseEntity<RouteConfig>> toggleRoute(@PathVariable String routeId,
                                                          @RequestParam boolean active) {
        return routeManagementService.toggleRoute(routeId, active)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }

    @GetMapping("/metrics")
    @Operation(summary = "Get current traffic metrics for all routes")
    public Mono<List<TrafficMetrics>> getCurrentMetrics() {
        return trafficAnalyzerService.getCurrentMetrics();
    }

    @GetMapping("/traffic/{routeId}")
    @Operation(summary = "Get recent traffic records for a route")
    public Flux<TrafficRecord> getRecentTraffic(@PathVariable String routeId,
                                                 @RequestParam(defaultValue = "100") int limit) {
        return trafficCaptureService.getRecentRecords(routeId, limit);
    }

    @GetMapping("/suggestions")
    @Operation(summary = "Get all optimization suggestions")
    public Flux<OptimizationSuggestion> getAllSuggestions() {
        return trafficAnalyzerService.getAllSuggestions();
    }

    @GetMapping("/suggestions/{routeId}")
    @Operation(summary = "Get optimization suggestions for a specific route")
    public Flux<OptimizationSuggestion> getSuggestions(@PathVariable String routeId) {
        return trafficAnalyzerService.getSuggestions(routeId);
    }

    @PostMapping("/suggestions/{suggestionId}/acknowledge")
    @Operation(summary = "Acknowledge an optimization suggestion")
    public Mono<ResponseEntity<Boolean>> acknowledgeSuggestion(@PathVariable String suggestionId) {
        return trafficAnalyzerService.acknowledgeSuggestion(suggestionId)
                .map(ResponseEntity::ok);
    }

    @PostMapping("/analysis/run")
    @Operation(summary = "Trigger manual traffic analysis")
    public Mono<ResponseEntity<String>> runAnalysis() {
        return trafficAnalyzerService.runAnalysis()
                .map(count -> ResponseEntity.ok("Analysis complete. Generated " + count + " suggestions"));
    }
}
