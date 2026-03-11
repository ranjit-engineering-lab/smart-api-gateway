package com.smartgateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "gateway")
public class GatewayProperties {

    private Traffic traffic = new Traffic();
    private Analysis analysis = new Analysis();
    private OpenApiSpec openapi = new OpenApiSpec();

    @Data
    public static class Traffic {
        private Capture capture = new Capture();

        @Data
        public static class Capture {
            private boolean enabled = true;
            private double sampleRate = 0.1;
            private int maxBodySize = 4096;
        }
    }

    @Data
    public static class Analysis {
        private String schedule = "0 0 * * * *";
        private int minRequestsThreshold = 100;
        private int windowHours = 1;
    }

    @Data
    public static class OpenApiSpec {
        private boolean autoGenerate = true;
        private String outputPath = "/tmp/generated-specs";
    }
}
