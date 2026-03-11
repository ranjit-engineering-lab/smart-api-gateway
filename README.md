# SmartAPI Gateway

A self-documenting API gateway that automatically generates OpenAPI specifications and suggests performance optimizations through LLM-powered traffic analysis.

---

## Architecture Overview

```
┌─────────────────────────────────────────────────────────────┐
│                     SmartAPI Gateway                        │
│                                                             │
│  ┌─────────────┐    ┌──────────────┐    ┌───────────────┐  │
│  │   Filters   │    │   Services   │    │  Controllers  │  │
│  │             │    │              │    │               │  │
│  │ • Traffic   │───▶│ • Traffic    │    │ • Management  │  │
│  │   Capture   │    │   Capture    │    │ • OpenAPI     │  │
│  │ • Auth      │    │ • OpenAI     │    │ • Analysis    │  │
│  │ • Logging   │    │ • OpenAPI    │    │ • Health      │  │
│  │ • RateLimit │    │   Generator  │    │ • Fallback    │  │
│  └─────────────┘    │ • Route Mgmt │    └───────────────┘  │
│                     │ • Analyzer   │                        │
│                     └──────┬───────┘                        │
│                            │                                │
│              ┌─────────────┼──────────────┐                 │
│              ▼             ▼              ▼                 │
│           Redis         OpenAI       Downstream             │
│           Cache          API         Services               │
└─────────────────────────────────────────────────────────────┘
```

## Features

- **Auto-Generated OpenAPI Specs** — Observes real HTTP traffic and builds live OpenAPI 3.0 documentation
- **LLM Traffic Analysis** — Sends traffic metrics to OpenAI GPT-4 and receives actionable optimization suggestions
- **Traffic Capture** — Configurable sampling (default 10%) captures request/response pairs to Redis
- **Pattern Detection** — Identifies anomalies, top clients, slow endpoints, and error spikes
- **Route Management** — CRUD API for managing gateway routes dynamically
- **Circuit Breaker** — Resilience4j integration with automatic fallbacks
- **Rate Limiting** — Redis-backed token bucket rate limiting per route
- **Metrics & Monitoring** — Prometheus + Grafana integration with custom gateway metrics
- **Kubernetes Ready** — HPA, PDB, Ingress, and rolling deployment manifests included

---

## Tech Stack

| Technology | Role |
|---|---|
| Java 17 | Core runtime |
| Spring Boot 3.2 | Application framework |
| Spring Cloud Gateway | Reverse proxy & routing |
| OpenAI GPT-4 API | Traffic analysis & suggestions |
| Redis 7 | Caching, rate limiting, metrics storage |
| Docker | Containerization |
| Kubernetes | Orchestration with HPA auto-scaling |
| Prometheus + Grafana | Observability stack |

---

## Project Structure

```
smart-api-gateway/
├── src/main/java/com/smartgateway/
│   ├── SmartApiGatewayApplication.java
│   ├── analyzer/
│   │   └── TrafficPatternAnalyzer.java
│   ├── config/
│   │   ├── GatewayConfig.java
│   │   ├── GatewayProperties.java
│   │   ├── OpenAiProperties.java
│   │   └── RedisConfig.java
│   ├── controller/
│   │   ├── FallbackController.java
│   │   ├── GatewayManagementController.java
│   │   ├── HealthController.java
│   │   ├── OpenApiController.java
│   │   └── TrafficAnalysisController.java
│   ├── dto/
│   │   ├── ApiResponse.java
│   │   └── TrafficAnalysisRequest.java
│   ├── filter/
│   │   ├── AuthenticationFilter.java
│   │   ├── RequestLoggingFilter.java
│   │   └── TrafficCaptureFilter.java
│   ├── model/
│   │   ├── ApiEndpointSpec.java
│   │   ├── OptimizationSuggestion.java
│   │   ├── RouteConfig.java
│   │   ├── TrafficMetrics.java
│   │   └── TrafficRecord.java
│   ├── service/
│   │   ├── OpenAiService.java
│   │   ├── OpenApiGeneratorService.java
│   │   ├── RouteManagementService.java
│   │   ├── TrafficAnalyzerService.java
│   │   └── TrafficCaptureService.java
│   └── util/
│       ├── GlobalExceptionHandler.java
│       ├── MetricsCollector.java
│       └── PathNormalizer.java
├── src/main/resources/
│   └── application.yml
├── k8s/
│   ├── 00-namespace-configmap.yaml
│   ├── 01-secrets.yaml
│   ├── 02-redis.yaml
│   ├── 03-gateway-deployment.yaml
│   └── 04-ingress-hpa.yaml
├── scripts/
│   ├── deploy.sh
│   └── prometheus.yml
├── docker-compose.yml
├── Dockerfile
└── pom.xml
```

---

## Quick Start

### Prerequisites
- Java 17+
- Docker & Docker Compose
- OpenAI API Key

### Local Development

```bash
# 1. Clone and configure
git clone https://github.com/ranjit-engineering-lab/smart-api-gateway
cd smart-api-gateway

export OPENAI_API_KEY=sk-your-key-here

# 2. Start with Docker Compose
docker-compose up -d

# 3. Verify the gateway is running
curl http://localhost:8080/gateway/health/status
```

### Access Points

| URL | Description |
|---|---|
| `http://localhost:8080/swagger-ui.html` | Swagger UI |
| `http://localhost:8080/gateway/openapi/spec` | Auto-generated OpenAPI spec |
| `http://localhost:8080/gateway/metrics` | Live traffic metrics |
| `http://localhost:8080/gateway/suggestions` | LLM optimization suggestions |
| `http://localhost:8080/gateway/routes` | Route management API |
| `http://localhost:3000` | Grafana dashboards |
| `http://localhost:9090` | Prometheus metrics |

---

## Configuration

### Key Properties (application.yml)

```yaml
gateway:
  traffic:
    capture:
      enabled: true
      sample-rate: 0.1        # Capture 10% of requests
      max-body-size: 4096     # Max body size to capture (bytes)
  analysis:
    schedule: "0 0 * * * *"  # Run analysis every hour
    min-requests-threshold: 100
    window-hours: 1

openai:
  api:
    model: gpt-4-turbo-preview
    max-tokens: 2000
    temperature: 0.3
```

### Environment Variables

| Variable | Description | Required |
|---|---|---|
| `OPENAI_API_KEY` | OpenAI API key | Yes |
| `REDIS_HOST` | Redis hostname | No (default: localhost) |
| `REDIS_PORT` | Redis port | No (default: 6379) |
| `REDIS_PASSWORD` | Redis password | No |
| `USER_SERVICE_URL` | Upstream user service | No |
| `ORDER_SERVICE_URL` | Upstream order service | No |
| `PRODUCT_SERVICE_URL` | Upstream product service | No |

---

## API Reference

### Route Management
```
GET    /gateway/routes              - List all routes
POST   /gateway/routes              - Create route
PUT    /gateway/routes/{id}         - Update route
DELETE /gateway/routes/{id}         - Delete route
PATCH  /gateway/routes/{id}/toggle  - Enable/disable route
```

### Traffic & Analytics
```
GET    /gateway/metrics             - Current traffic metrics
GET    /gateway/traffic/{routeId}   - Recent traffic records
GET    /gateway/analysis/patterns   - Deep pattern analysis
```

### AI Suggestions
```
GET    /gateway/suggestions                        - All suggestions
GET    /gateway/suggestions/{routeId}              - By route
POST   /gateway/suggestions/{id}/acknowledge       - Acknowledge
POST   /gateway/analysis/run                       - Trigger analysis
```

### OpenAPI Generation
```
GET    /gateway/openapi/spec         - Get cached spec
POST   /gateway/openapi/generate     - Force regenerate
GET    /gateway/openapi/spec/download - Download as JSON
```

---

## Kubernetes Deployment

```bash
# Update secrets with real values
vim k8s/01-secrets.yaml

# Deploy everything
chmod +x scripts/deploy.sh
./scripts/deploy.sh 1.0.0

# Access locally
kubectl port-forward svc/smart-api-gateway-service 8080:80 -n smart-gateway
```

The HPA will automatically scale from 2 to 10 replicas based on CPU (>70%) and memory (>80%) utilization.

---

## How LLM Analysis Works

1. **Capture** — The `TrafficCaptureFilter` samples traffic and stores records in Redis
2. **Aggregate** — `TrafficCaptureService` computes P50/P95/P99 latencies, error rates, and RPS
3. **Analyze** — `TrafficAnalyzerService` (runs hourly by default) sends metrics to OpenAI GPT-4
4. **Suggest** — GPT-4 returns structured JSON suggestions (rate limiting, caching, circuit breakers, etc.)
5. **Store** — Suggestions are persisted in Redis with TTL and exposed via REST API
6. **Acknowledge** — Operators can acknowledge suggestions to track which have been addressed

---

## License

MIT License — see LICENSE file for details.
