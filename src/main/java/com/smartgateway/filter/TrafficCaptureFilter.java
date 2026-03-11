package com.smartgateway.filter;

import com.smartgateway.config.GatewayProperties;
import com.smartgateway.model.TrafficRecord;
import com.smartgateway.service.TrafficCaptureService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Publisher;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Slf4j
@Component
public class TrafficCaptureFilter extends AbstractGatewayFilterFactory<TrafficCaptureFilter.Config> {

    private final TrafficCaptureService trafficCaptureService;
    private final GatewayProperties gatewayProperties;

    public TrafficCaptureFilter(TrafficCaptureService trafficCaptureService,
                                GatewayProperties gatewayProperties) {
        super(Config.class);
        this.trafficCaptureService = trafficCaptureService;
        this.gatewayProperties = gatewayProperties;
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            if (!gatewayProperties.getTraffic().getCapture().isEnabled()) {
                return chain.filter(exchange);
            }

            double sampleRate = gatewayProperties.getTraffic().getCapture().getSampleRate();
            boolean sampled = Math.random() < sampleRate;

            String recordId = UUID.randomUUID().toString();
            Instant startTime = Instant.now();
            AtomicLong startNanos = new AtomicLong(System.nanoTime());

            ServerHttpRequest request = exchange.getRequest();
            String routeId = getRouteId(exchange);
            String clientIp = getClientIp(request);

            Map<String, String> requestHeaders = request.getHeaders().toSingleValueMap();

            if (!sampled) {
                return chain.filter(exchange).then(Mono.fromRunnable(() ->
                        trafficCaptureService.recordBasicMetrics(routeId,
                                request.getMethod().name(),
                                request.getPath().toString(),
                                exchange.getResponse().getStatusCode() != null
                                        ? exchange.getResponse().getStatusCode().value() : 0,
                                (System.nanoTime() - startNanos.get()) / 1_000_000)
                ));
            }

            int maxBodySize = gatewayProperties.getTraffic().getCapture().getMaxBodySize();
            StringBuilder requestBodyBuilder = new StringBuilder();

            ServerHttpRequestDecorator requestDecorator = new ServerHttpRequestDecorator(request) {
                @Override
                public Flux<DataBuffer> getBody() {
                    return super.getBody().doOnNext(dataBuffer -> {
                        byte[] bytes = new byte[Math.min(dataBuffer.readableByteCount(), maxBodySize)];
                        dataBuffer.read(bytes);
                        DataBufferUtils.release(dataBuffer);
                        requestBodyBuilder.append(new String(bytes, StandardCharsets.UTF_8));
                    });
                }
            };

            StringBuilder responseBodyBuilder = new StringBuilder();
            ServerHttpResponse originalResponse = exchange.getResponse();

            ServerHttpResponseDecorator responseDecorator = new ServerHttpResponseDecorator(originalResponse) {
                @Override
                public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
                    if (body instanceof Flux) {
                        Flux<? extends DataBuffer> fluxBody = (Flux<? extends DataBuffer>) body;
                        return super.writeWith(fluxBody.doOnNext(dataBuffer -> {
                            byte[] bytes = new byte[Math.min(dataBuffer.readableByteCount(), maxBodySize)];
                            dataBuffer.read(bytes);
                            DataBufferUtils.release(dataBuffer);
                            responseBodyBuilder.append(new String(bytes, StandardCharsets.UTF_8));
                        }));
                    }
                    return super.writeWith(body);
                }
            };

            ServerWebExchange mutatedExchange = exchange.mutate()
                    .request(requestDecorator)
                    .response(responseDecorator)
                    .build();

            return chain.filter(mutatedExchange).then(Mono.fromRunnable(() -> {
                long durationMs = (System.nanoTime() - startNanos.get()) / 1_000_000;
                int statusCode = originalResponse.getStatusCode() != null
                        ? originalResponse.getStatusCode().value() : 0;

                TrafficRecord record = TrafficRecord.builder()
                        .id(recordId)
                        .routeId(routeId)
                        .method(request.getMethod().name())
                        .path(request.getPath().toString())
                        .queryString(request.getURI().getQuery())
                        .requestHeaders(requestHeaders)
                        .requestBody(requestBodyBuilder.toString())
                        .statusCode(statusCode)
                        .responseHeaders(originalResponse.getHeaders().toSingleValueMap())
                        .responseBody(responseBodyBuilder.toString())
                        .durationMs(durationMs)
                        .clientIp(clientIp)
                        .timestamp(startTime)
                        .sampled(true)
                        .build();

                trafficCaptureService.captureTraffic(record)
                        .subscribe(
                                null,
                                error -> log.error("Failed to capture traffic record: {}", error.getMessage())
                        );
            }));
        };
    }

    private String getRouteId(ServerWebExchange exchange) {
        Object routeId = exchange.getAttributes().get("org.springframework.cloud.gateway.support.ServerWebExchangeUtils.gatewayRoute");
        if (routeId != null) {
            return routeId.toString();
        }
        return exchange.getRequest().getPath().toString();
    }

    private String getClientIp(ServerHttpRequest request) {
        String xForwardedFor = request.getHeaders().getFirst("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return xForwardedFor.split(",")[0].trim();
        }
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        return remoteAddress != null ? remoteAddress.getAddress().getHostAddress() : "unknown";
    }

    public static class Config {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
