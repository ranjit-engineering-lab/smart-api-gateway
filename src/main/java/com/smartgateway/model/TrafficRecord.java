package com.smartgateway.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TrafficRecord {

    private String id;
    private String routeId;
    private String method;
    private String path;
    private String queryString;
    private Map<String, String> requestHeaders;
    private String requestBody;
    private int statusCode;
    private Map<String, String> responseHeaders;
    private String responseBody;
    private long durationMs;
    private String clientIp;
    private Instant timestamp;
    private boolean sampled;
}
