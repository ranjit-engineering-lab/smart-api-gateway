package com.smartgateway.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OptimizationSuggestion {

    private String id;
    private String routeId;
    private SuggestionType type;
    private Priority priority;
    private String title;
    private String description;
    private List<String> actionItems;
    private String impact;
    private String rationale;
    private Instant generatedAt;
    private boolean acknowledged;

    public enum SuggestionType {
        RATE_LIMITING,
        CACHING,
        CIRCUIT_BREAKER,
        LOAD_BALANCING,
        TIMEOUT,
        RETRY_POLICY,
        SECURITY,
        PERFORMANCE,
        DOCUMENTATION,
        ERROR_HANDLING
    }

    public enum Priority {
        CRITICAL,
        HIGH,
        MEDIUM,
        LOW,
        INFO
    }
}
