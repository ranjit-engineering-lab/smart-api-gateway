package com.smartgateway;

import com.smartgateway.util.PathNormalizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import static org.junit.jupiter.api.Assertions.*;

class PathNormalizerTest {

    private PathNormalizer pathNormalizer;

    @BeforeEach
    void setUp() {
        pathNormalizer = new PathNormalizer();
    }

    @Test
    void normalizeNumericId() {
        String path = "/api/users/123";
        String result = pathNormalizer.normalize(path);
        assertEquals("/api/users/{id}", result);
    }

    @Test
    void normalizeUuidPath() {
        String path = "/api/orders/550e8400-e29b-41d4-a716-446655440000";
        String result = pathNormalizer.normalize(path);
        assertEquals("/api/orders/{id}", result);
    }

    @Test
    void normalizeNestedPath() {
        String path = "/api/users/42/orders/99";
        String result = pathNormalizer.normalize(path);
        assertEquals("/api/users/{id}/orders/{id}", result);
    }

    @Test
    void preserveNonIdSegments() {
        String path = "/api/products/list";
        String result = pathNormalizer.normalize(path);
        assertEquals("/api/products/list", result);
    }

    @Test
    void handleRootPath() {
        String path = "/";
        String result = pathNormalizer.normalize(path);
        assertEquals("/", result);
    }

    @Test
    void handleNullPath() {
        String result = pathNormalizer.normalize(null);
        assertEquals("/", result);
    }
}
