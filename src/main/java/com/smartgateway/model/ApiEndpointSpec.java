package com.smartgateway.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiEndpointSpec {

    private String routeId;
    private String method;
    private String path;
    private String summary;
    private String description;
    private List<ParameterSpec> parameters;
    private RequestBodySpec requestBody;
    private Map<String, ResponseSpec> responses;
    private Set<String> tags;
    private long totalRequests;
    private double avgResponseTimeMs;
    private double errorRate;
    private Instant firstSeen;
    private Instant lastSeen;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParameterSpec {
        private String name;
        private String in;
        private boolean required;
        private String description;
        private SchemaSpec schema;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RequestBodySpec {
        private boolean required;
        private Map<String, MediaTypeSpec> content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ResponseSpec {
        private String description;
        private Map<String, MediaTypeSpec> content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MediaTypeSpec {
        private SchemaSpec schema;
        private Map<String, Object> example;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SchemaSpec {
        private String type;
        private String format;
        private Map<String, SchemaSpec> properties;
        private SchemaSpec items;
        private List<String> required;
    }
}
