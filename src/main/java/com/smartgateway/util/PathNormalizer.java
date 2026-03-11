package com.smartgateway.util;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
public class PathNormalizer {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern NUMERIC_ID_PATTERN =
            Pattern.compile("(?<=/)(\\d+)(?=/|$)");
    private static final Pattern HEX_ID_PATTERN =
            Pattern.compile("(?<=/)[0-9a-f]{24}(?=/|$)");

    public String normalize(String path) {
        if (path == null || path.isEmpty()) return "/";

        String normalized = path;
        normalized = UUID_PATTERN.matcher(normalized).replaceAll("{id}");
        normalized = NUMERIC_ID_PATTERN.matcher(normalized).replaceAll("{id}");
        normalized = HEX_ID_PATTERN.matcher(normalized).replaceAll("{id}");

        // Remove trailing slash
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        return normalized;
    }

    public String extractRouteTemplate(String path) {
        String normalized = normalize(path);
        String[] segments = normalized.split("/");
        StringBuilder template = new StringBuilder();

        for (String segment : segments) {
            if (segment.isEmpty()) continue;
            template.append("/");
            if (isLikelyId(segment)) {
                template.append("{id}");
            } else {
                template.append(segment);
            }
        }

        return template.length() == 0 ? "/" : template.toString();
    }

    private boolean isLikelyId(String segment) {
        return segment.matches("\\d+")
                || segment.matches("[0-9a-f-]{36}")
                || segment.matches("[0-9a-f]{24}")
                || segment.equals("{id}");
    }
}
