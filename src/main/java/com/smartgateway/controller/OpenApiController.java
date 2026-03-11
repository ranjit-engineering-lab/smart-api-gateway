package com.smartgateway.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartgateway.service.OpenApiGeneratorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/gateway/openapi")
@RequiredArgsConstructor
@Tag(name = "OpenAPI Generation", description = "APIs for auto-generating OpenAPI specifications from traffic")
public class OpenApiController {

    private final OpenApiGeneratorService openApiGeneratorService;
    private final ObjectMapper objectMapper;

    @GetMapping("/spec")
    @Operation(summary = "Get auto-generated OpenAPI spec",
            description = "Returns cached OpenAPI spec or generates a new one from traffic data")
    public Mono<ResponseEntity<Map<String, Object>>> getSpec() {
        return openApiGeneratorService.getCachedSpec()
                .map(spec -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(spec))
                .onErrorResume(error -> {
                    log.error("Failed to get OpenAPI spec: {}", error.getMessage());
                    return Mono.just(ResponseEntity.<Map<String, Object>>internalServerError().build());
                });
    }

    @PostMapping("/generate")
    @Operation(summary = "Force regenerate OpenAPI spec",
            description = "Forces a fresh generation of the OpenAPI spec from current traffic data")
    public Mono<ResponseEntity<Map<String, Object>>> regenerateSpec() {
        return openApiGeneratorService.generateFullSpec()
                .map(spec -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(spec))
                .onErrorResume(error -> {
                    log.error("Failed to regenerate OpenAPI spec: {}", error.getMessage());
                    return Mono.just(ResponseEntity.<Map<String, Object>>internalServerError().build());
                });
    }

    @GetMapping(value = "/spec/download", produces = "application/yaml")
    @Operation(summary = "Download OpenAPI spec as YAML")
    public Mono<ResponseEntity<String>> downloadSpec() {
        return openApiGeneratorService.getCachedSpec()
                .map(spec -> {
                    try {
                        String json = objectMapper.writeValueAsString(spec);
                        return ResponseEntity.ok()
                                .header(HttpHeaders.CONTENT_DISPOSITION,
                                        "attachment; filename=\"openapi-spec.json\"")
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(json);
                    } catch (Exception e) {
                        return ResponseEntity.<String>internalServerError().build();
                    }
                });
    }
}
