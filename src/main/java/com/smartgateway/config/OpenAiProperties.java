package com.smartgateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "openai.api")
public class OpenAiProperties {

    private String key;
    private String baseUrl = "https://api.openai.com/v1";
    private String model = "gpt-4-turbo-preview";
    private int maxTokens = 2000;
    private double temperature = 0.3;
}
