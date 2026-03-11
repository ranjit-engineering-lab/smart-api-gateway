package com.smartgateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SmartApiGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartApiGatewayApplication.class, args);
    }
}
