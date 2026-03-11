package com.smartgateway.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RouteConfig {

    private String id;
    private String uri;
    private List<String> predicates;
    private List<FilterConfig> filters;
    private Map<String, Object> metadata;
    private int order;
    private boolean active;
    private Instant createdAt;
    private Instant updatedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FilterConfig {
        private String name;
        private Map<String, Object> args;
    }
}
