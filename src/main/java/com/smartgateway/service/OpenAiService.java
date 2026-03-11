package com.smartgateway.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartgateway.config.OpenAiProperties;
import com.smartgateway.model.OptimizationSuggestion;
import com.smartgateway.model.TrafficMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.*;

@Slf4j
@Service
public class OpenAiService {

    private final WebClient openAiWebClient;
    private final OpenAiProperties openAiProperties;
    private final ObjectMapper objectMapper;

    public OpenAiService(@Qualifier("openAiWebClient") WebClient openAiWebClient,
                         OpenAiProperties openAiProperties,
                         ObjectMapper objectMapper) {
        this.openAiWebClient = openAiWebClient;
        this.openAiProperties = openAiProperties;
        this.objectMapper = objectMapper;
    }

    public Mono<List<OptimizationSuggestion>> analyzeTrafficAndSuggest(List<TrafficMetrics> metricsList) {
        String prompt = buildAnalysisPrompt(metricsList);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", openAiProperties.getModel());
        requestBody.put("max_tokens", openAiProperties.getMaxTokens());
        requestBody.put("temperature", openAiProperties.getTemperature());

        List<Map<String, String>> messages = new ArrayList<>();
        Map<String, String> systemMessage = new HashMap<>();
        systemMessage.put("role", "system");
        systemMessage.put("content", getSystemPrompt());
        messages.add(systemMessage);

        Map<String, String> userMessage = new HashMap<>();
        userMessage.put("role", "user");
        userMessage.put("content", prompt);
        messages.add(userMessage);

        requestBody.put("messages", messages);

        return openAiWebClient.post()
                .uri("/chat/completions")
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .map(response -> parseOptimizationSuggestions(response, metricsList))
                .onErrorResume(error -> {
                    log.error("OpenAI API call failed: {}", error.getMessage());
                    return Mono.just(getFallbackSuggestions(metricsList));
                });
    }

    public Mono<String> generateOpenApiDescription(String routeId, String method, String path,
                                                    String requestSample, String responseSample) {
        String prompt = String.format("""
                Analyze this API endpoint and generate a concise OpenAPI description:
                
                Route ID: %s
                Method: %s
                Path: %s
                
                Request Sample:
                %s
                
                Response Sample:
                %s
                
                Provide a JSON response with fields: summary, description, tags (array).
                Keep it concise and professional.
                """, routeId, method, path, requestSample, responseSample);

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", openAiProperties.getModel());
        requestBody.put("max_tokens", 500);
        requestBody.put("temperature", 0.2);

        List<Map<String, String>> messages = new ArrayList<>();
        Map<String, String> userMessage = new HashMap<>();
        userMessage.put("role", "user");
        userMessage.put("content", prompt);
        messages.add(userMessage);
        requestBody.put("messages", messages);

        return openAiWebClient.post()
                .uri("/chat/completions")
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .map(response -> {
                    JsonNode choices = response.get("choices");
                    if (choices != null && choices.isArray() && !choices.isEmpty()) {
                        return choices.get(0).get("message").get("content").asText();
                    }
                    return "{}";
                })
                .onErrorReturn("{}");
    }

    private String getSystemPrompt() {
        return """
                You are an expert API gateway optimization specialist with deep knowledge of
                microservices, performance engineering, and API design best practices.
                
                When analyzing API traffic metrics, you:
                1. Identify performance bottlenecks and suggest concrete solutions
                2. Recommend appropriate rate limiting strategies
                3. Suggest caching opportunities with specific TTL values
                4. Identify error patterns and recommend error handling improvements
                5. Suggest security enhancements based on traffic patterns
                6. Recommend circuit breaker configurations
                
                Always respond with valid JSON in the specified format.
                """;
    }

    private String buildAnalysisPrompt(List<TrafficMetrics> metricsList) {
        StringBuilder sb = new StringBuilder();
        sb.append("Analyze the following API gateway traffic metrics and provide optimization suggestions:\n\n");

        for (TrafficMetrics metrics : metricsList) {
            sb.append(String.format("""
                    Route: %s
                    Path: %s | Method: %s
                    Total Requests: %d | RPS: %.2f
                    Error Rate: %.2f%% | Failed: %d
                    Avg Response: %.0fms | P50: %.0fms | P95: %.0fms | P99: %.0fms | Max: %.0fms
                    Status Distribution: %s
                    
                    """,
                    metrics.getRouteId(),
                    metrics.getPath(),
                    metrics.getMethod(),
                    metrics.getTotalRequests(),
                    metrics.getRequestsPerSecond(),
                    metrics.getErrorRate(),
                    metrics.getFailedRequests(),
                    metrics.getAvgResponseTimeMs(),
                    metrics.getP50ResponseTimeMs(),
                    metrics.getP95ResponseTimeMs(),
                    metrics.getP99ResponseTimeMs(),
                    metrics.getMaxResponseTimeMs(),
                    metrics.getStatusCodeDistribution()
            ));
        }

        sb.append("""
                Provide your analysis as a JSON array of suggestions with this structure:
                [
                  {
                    "routeId": "...",
                    "type": "RATE_LIMITING|CACHING|CIRCUIT_BREAKER|PERFORMANCE|SECURITY|ERROR_HANDLING|TIMEOUT|RETRY_POLICY|DOCUMENTATION|LOAD_BALANCING",
                    "priority": "CRITICAL|HIGH|MEDIUM|LOW|INFO",
                    "title": "Short title",
                    "description": "Detailed description",
                    "actionItems": ["action 1", "action 2"],
                    "impact": "Expected impact",
                    "rationale": "Why this is important"
                  }
                ]
                """);

        return sb.toString();
    }

    private List<OptimizationSuggestion> parseOptimizationSuggestions(
            JsonNode response, List<TrafficMetrics> metricsList) {
        try {
            JsonNode choices = response.get("choices");
            if (choices == null || !choices.isArray() || choices.isEmpty()) {
                return getFallbackSuggestions(metricsList);
            }

            String content = choices.get(0).get("message").get("content").asText();
            content = content.replaceAll("```json\\n?", "").replaceAll("```\\n?", "").trim();

            JsonNode suggestionsNode = objectMapper.readTree(content);
            List<OptimizationSuggestion> suggestions = new ArrayList<>();

            if (suggestionsNode.isArray()) {
                for (JsonNode node : suggestionsNode) {
                    OptimizationSuggestion suggestion = buildSuggestionFromNode(node);
                    suggestions.add(suggestion);
                }
            }

            return suggestions;
        } catch (Exception e) {
            log.error("Failed to parse OpenAI suggestions: {}", e.getMessage());
            return getFallbackSuggestions(metricsList);
        }
    }

    private OptimizationSuggestion buildSuggestionFromNode(JsonNode node) {
        List<String> actionItems = new ArrayList<>();
        JsonNode actionNode = node.get("actionItems");
        if (actionNode != null && actionNode.isArray()) {
            actionNode.forEach(a -> actionItems.add(a.asText()));
        }

        OptimizationSuggestion.SuggestionType type;
        try {
            type = OptimizationSuggestion.SuggestionType.valueOf(
                    node.has("type") ? node.get("type").asText() : "PERFORMANCE");
        } catch (IllegalArgumentException e) {
            type = OptimizationSuggestion.SuggestionType.PERFORMANCE;
        }

        OptimizationSuggestion.Priority priority;
        try {
            priority = OptimizationSuggestion.Priority.valueOf(
                    node.has("priority") ? node.get("priority").asText() : "MEDIUM");
        } catch (IllegalArgumentException e) {
            priority = OptimizationSuggestion.Priority.MEDIUM;
        }

        return OptimizationSuggestion.builder()
                .id(UUID.randomUUID().toString())
                .routeId(node.has("routeId") ? node.get("routeId").asText() : "unknown")
                .type(type)
                .priority(priority)
                .title(node.has("title") ? node.get("title").asText() : "")
                .description(node.has("description") ? node.get("description").asText() : "")
                .actionItems(actionItems)
                .impact(node.has("impact") ? node.get("impact").asText() : "")
                .rationale(node.has("rationale") ? node.get("rationale").asText() : "")
                .generatedAt(Instant.now())
                .acknowledged(false)
                .build();
    }

    private List<OptimizationSuggestion> getFallbackSuggestions(List<TrafficMetrics> metricsList) {
        List<OptimizationSuggestion> suggestions = new ArrayList<>();

        for (TrafficMetrics metrics : metricsList) {
            if (metrics.getErrorRate() > 5.0) {
                suggestions.add(OptimizationSuggestion.builder()
                        .id(UUID.randomUUID().toString())
                        .routeId(metrics.getRouteId())
                        .type(OptimizationSuggestion.SuggestionType.CIRCUIT_BREAKER)
                        .priority(OptimizationSuggestion.Priority.HIGH)
                        .title("High Error Rate Detected")
                        .description(String.format("Route %s has %.1f%% error rate",
                                metrics.getRouteId(), metrics.getErrorRate()))
                        .actionItems(Arrays.asList(
                                "Enable circuit breaker with 50% failure threshold",
                                "Set 5 second wait duration in open state",
                                "Investigate downstream service health"))
                        .impact("Prevent cascade failures and improve system resilience")
                        .rationale("Error rate exceeds 5% threshold")
                        .generatedAt(Instant.now())
                        .build());
            }

            if (metrics.getP95ResponseTimeMs() > 1000) {
                suggestions.add(OptimizationSuggestion.builder()
                        .id(UUID.randomUUID().toString())
                        .routeId(metrics.getRouteId())
                        .type(OptimizationSuggestion.SuggestionType.CACHING)
                        .priority(OptimizationSuggestion.Priority.MEDIUM)
                        .title("High P95 Response Time")
                        .description(String.format("P95 latency is %.0fms for route %s",
                                metrics.getP95ResponseTimeMs(), metrics.getRouteId()))
                        .actionItems(Arrays.asList(
                                "Enable Redis caching for GET responses",
                                "Set appropriate TTL based on data freshness requirements",
                                "Review database query performance"))
                        .impact("Reduce response time by 60-80% for cached responses")
                        .rationale("P95 exceeds 1 second SLA target")
                        .generatedAt(Instant.now())
                        .build());
            }
        }

        return suggestions;
    }
}
