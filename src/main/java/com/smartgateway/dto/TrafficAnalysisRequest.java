package com.smartgateway.dto;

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
public class TrafficAnalysisRequest {

    private List<String> routeIds;
    private Instant from;
    private Instant to;
    private boolean includeDetails;
    private int minRequestThreshold;
}
