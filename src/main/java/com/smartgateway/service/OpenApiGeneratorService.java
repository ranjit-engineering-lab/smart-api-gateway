package com.smartgateway.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartgateway.model.ApiEndpointSpec;
import com.smartgateway.model.TrafficRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.route.RouteLocator;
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
public class OpenApiGeneratorService {

    private static final String SPEC_CACHE_KEY = "openapi:generated:spec";
    private static final String ENDPOINT_SPEC_PREFIX = "openapi:endpoint:";
    private static final Duration SPEC_TTL = Duration.ofHours(1);

    private final TrafficCaptureService trafficCaptureService;
    private final OpenAiService openAiService;
    private final RouteLocator routeLocator;
    private final ReactiveRedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    public Mono<Map<String, Object>> generateFullSpec() {
        return buildEndpointSpecs()
                .collectList()
                .map(this::buildOpenApiDocument)
                .flatMap(spec -> cacheSpec(spec).thenReturn(spec));
    }

    private Flux<ApiEndpointSpec> buildEndpointSpecs() {
        return trafficCaptureService.getAllRecentRecords(5000)
                .groupBy(record -> record.getMethod() + ":" + normalizePath(record.getPath()))
                .flatMap(group -> group.collectList().flatMap(records -> buildEndpointSpec(group.key(), records)));
    }

    private Mono<ApiEndpointSpec> buildEndpointSpec(String key, List<TrafficRecord> records) {
        if (records.isEmpty()) return Mono.empty();

        TrafficRecord sample = records.get(0);
        String method = sample.getMethod();
        String path = normalizePath(sample.getPath());
        String routeId = sample.getRouteId();

        long totalRequests = records.size();
        double avgResponseTime = records.stream()
                .mapToLong(TrafficRecord::getDurationMs)
                .average()
                .orElse(0);
        long failedRequests = records.stream()
                .filter(r -> r.getStatusCode() >= 400)
                .count();
        double errorRate = totalRequests > 0 ? (double) failedRequests / totalRequests * 100 : 0;

        Instant firstSeen = records.stream()
                .map(TrafficRecord::getTimestamp)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(Instant.now());

        Instant lastSeen = records.stream()
                .map(TrafficRecord::getTimestamp)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(Instant.now());

        List<ApiEndpointSpec.ParameterSpec> parameters = extractParameters(sample);
        Map<String, ApiEndpointSpec.ResponseSpec> responses = buildResponseSpecs(records);

        String requestSample = sample.getRequestBody() != null ? sample.getRequestBody() : "";
        String responseSample = records.stream()
                .filter(r -> r.getResponseBody() != null && !r.getResponseBody().isEmpty())
                .findFirst()
                .map(TrafficRecord::getResponseBody)
                .orElse("");

        return openAiService.generateOpenApiDescription(routeId, method, path, requestSample, responseSample)
                .map(description -> {
                    String summary = "Endpoint " + method + " " + path;
                    String desc = "Auto-generated from traffic analysis";
                    Set<String> tags = new HashSet<>();
                    tags.add(routeId);

                    try {
                        com.fasterxml.jackson.databind.JsonNode descNode = objectMapper.readTree(description);
                        if (descNode.has("summary")) summary = descNode.get("summary").asText();
                        if (descNode.has("description")) desc = descNode.get("description").asText();
                        if (descNode.has("tags") && descNode.get("tags").isArray()) {
                            descNode.get("tags").forEach(t -> tags.add(t.asText()));
                        }
                    } catch (Exception ignored) {}

                    return ApiEndpointSpec.builder()
                            .routeId(routeId)
                            .method(method)
                            .path(path)
                            .summary(summary)
                            .description(desc)
                            .parameters(parameters)
                            .responses(responses)
                            .tags(tags)
                            .totalRequests(totalRequests)
                            .avgResponseTimeMs(avgResponseTime)
                            .errorRate(errorRate)
                            .firstSeen(firstSeen)
                            .lastSeen(lastSeen)
                            .build();
                });
    }

    private List<ApiEndpointSpec.ParameterSpec> extractParameters(TrafficRecord record) {
        List<ApiEndpointSpec.ParameterSpec> params = new ArrayList<>();

        // Extract path parameters
        String path = record.getPath();
        if (path != null) {
            String[] segments = path.split("/");
            for (String segment : segments) {
                if (segment.matches("\\d+") || segment.matches("[0-9a-f-]{36}")) {
                    params.add(ApiEndpointSpec.ParameterSpec.builder()
                            .name("id")
                            .in("path")
                            .required(true)
                            .description("Resource identifier")
                            .schema(ApiEndpointSpec.SchemaSpec.builder()
                                    .type("string")
                                    .build())
                            .build());
                }
            }
        }

        // Extract query parameters
        if (record.getQueryString() != null && !record.getQueryString().isEmpty()) {
            Arrays.stream(record.getQueryString().split("&")).forEach(param -> {
                String[] parts = param.split("=");
                if (parts.length >= 1) {
                    params.add(ApiEndpointSpec.ParameterSpec.builder()
                            .name(parts[0])
                            .in("query")
                            .required(false)
                            .description("Query parameter: " + parts[0])
                            .schema(ApiEndpointSpec.SchemaSpec.builder()
                                    .type("string")
                                    .build())
                            .build());
                }
            });
        }

        return params;
    }

    private Map<String, ApiEndpointSpec.ResponseSpec> buildResponseSpecs(List<TrafficRecord> records) {
        Map<String, ApiEndpointSpec.ResponseSpec> responses = new LinkedHashMap<>();

        Map<Integer, Optional<TrafficRecord>> samplesByStatus = records.stream()
                .collect(Collectors.groupingBy(
                        TrafficRecord::getStatusCode,
                        Collectors.reducing((a, b) -> a)
                ));

        samplesByStatus.forEach((statusCode, sampleOpt) -> {
            String description = getStatusDescription(statusCode);
            Map<String, ApiEndpointSpec.MediaTypeSpec> content = new LinkedHashMap<>();

            sampleOpt.filter(r -> r.getResponseBody() != null && !r.getResponseBody().isEmpty())
                    .ifPresent(r -> {
                        try {
                            Map<String, Object> example = objectMapper.readValue(
                                    r.getResponseBody(), Map.class);
                            content.put("application/json", ApiEndpointSpec.MediaTypeSpec.builder()
                                    .schema(ApiEndpointSpec.SchemaSpec.builder()
                                            .type("object")
                                            .build())
                                    .example(example)
                                    .build());
                        } catch (Exception ignored) {}
                    });

            responses.put(String.valueOf(statusCode), ApiEndpointSpec.ResponseSpec.builder()
                    .description(description)
                    .content(content)
                    .build());
        });

        return responses;
    }

    private String getStatusDescription(int statusCode) {
        return switch (statusCode / 100) {
            case 2 -> "Successful response";
            case 3 -> "Redirect response";
            case 4 -> "Client error response";
            case 5 -> "Server error response";
            default -> "Response";
        };
    }

    private String normalizePath(String path) {
        if (path == null) return "/";
        return path.replaceAll("/\\d+", "/{id}")
                .replaceAll("/[0-9a-f-]{36}", "/{id}");
    }

    private Map<String, Object> buildOpenApiDocument(List<ApiEndpointSpec> endpoints) {
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("openapi", "3.0.3");

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", "SmartAPI Gateway - Auto-Generated API Specification");
        info.put("description", "Automatically generated OpenAPI specification from traffic analysis");
        info.put("version", "1.0.0");
        info.put("contact", Map.of("name", "SmartAPI Gateway", "email", "api@gateway.com"));
        spec.put("info", info);

        List<Map<String, Object>> servers = new ArrayList<>();
        servers.add(Map.of("url", "http://localhost:8080", "description", "Gateway Server"));
        spec.put("servers", servers);

        Map<String, List<Map<String, Object>>> paths = new LinkedHashMap<>();
        for (ApiEndpointSpec endpoint : endpoints) {
            paths.computeIfAbsent(endpoint.getPath(), k -> new ArrayList<>())
                    .add(buildOperationObject(endpoint));
        }

        Map<String, Map<String, Object>> pathsSpec = new LinkedHashMap<>();
        for (ApiEndpointSpec endpoint : endpoints) {
            String path = endpoint.getPath();
            pathsSpec.computeIfAbsent(path, k -> new LinkedHashMap<>())
                    .put(endpoint.getMethod().toLowerCase(), buildOperationObject(endpoint));
        }
        spec.put("paths", pathsSpec);

        spec.put("components", buildComponents());

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("generatedAt", Instant.now().toString());
        metadata.put("totalEndpoints", endpoints.size());
        metadata.put("generatedBy", "SmartAPI Gateway v1.0");
        spec.put("x-gateway-metadata", metadata);

        return spec;
    }

    private Map<String, Object> buildOperationObject(ApiEndpointSpec endpoint) {
        Map<String, Object> operation = new LinkedHashMap<>();
        operation.put("summary", endpoint.getSummary());
        operation.put("description", endpoint.getDescription());
        operation.put("tags", new ArrayList<>(endpoint.getTags() != null ? endpoint.getTags() : new HashSet<>()));
        operation.put("operationId", generateOperationId(endpoint.getMethod(), endpoint.getPath()));

        if (endpoint.getParameters() != null && !endpoint.getParameters().isEmpty()) {
            List<Map<String, Object>> params = endpoint.getParameters().stream()
                    .map(p -> {
                        Map<String, Object> param = new LinkedHashMap<>();
                        param.put("name", p.getName());
                        param.put("in", p.getIn());
                        param.put("required", p.isRequired());
                        param.put("description", p.getDescription());
                        if (p.getSchema() != null) {
                            param.put("schema", Map.of("type", p.getSchema().getType()));
                        }
                        return param;
                    })
                    .collect(Collectors.toList());
            operation.put("parameters", params);
        }

        if (endpoint.getResponses() != null) {
            Map<String, Object> responses = new LinkedHashMap<>();
            endpoint.getResponses().forEach((code, resp) -> {
                Map<String, Object> responseObj = new LinkedHashMap<>();
                responseObj.put("description", resp.getDescription());
                responses.put(code, responseObj);
            });
            operation.put("responses", responses);
        }

        Map<String, Object> xMetrics = new LinkedHashMap<>();
        xMetrics.put("totalRequests", endpoint.getTotalRequests());
        xMetrics.put("avgResponseTimeMs", endpoint.getAvgResponseTimeMs());
        xMetrics.put("errorRate", endpoint.getErrorRate());
        xMetrics.put("firstSeen", endpoint.getFirstSeen() != null ? endpoint.getFirstSeen().toString() : null);
        xMetrics.put("lastSeen", endpoint.getLastSeen() != null ? endpoint.getLastSeen().toString() : null);
        operation.put("x-traffic-metrics", xMetrics);

        return operation;
    }

    private Map<String, Object> buildComponents() {
        Map<String, Object> components = new LinkedHashMap<>();
        Map<String, Object> schemas = new LinkedHashMap<>();

        schemas.put("ErrorResponse", Map.of(
                "type", "object",
                "properties", Map.of(
                        "status", Map.of("type", "integer"),
                        "error", Map.of("type", "string"),
                        "message", Map.of("type", "string"),
                        "timestamp", Map.of("type", "string", "format", "date-time")
                )
        ));

        components.put("schemas", schemas);
        return components;
    }

    private String generateOperationId(String method, String path) {
        return method.toLowerCase() + path.replaceAll("[^a-zA-Z0-9]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
    }

    private Mono<Boolean> cacheSpec(Map<String, Object> spec) {
        return redisTemplate.opsForValue()
                .set(SPEC_CACHE_KEY, spec, SPEC_TTL)
                .onErrorReturn(false);
    }

    public Mono<Map<String, Object>> getCachedSpec() {
        return redisTemplate.opsForValue()
                .get(SPEC_CACHE_KEY)
                .cast(Map.class)
                .cast(Map.class)
                .map(m -> (Map<String, Object>) m)
                .switchIfEmpty(generateFullSpec());
    }
}
