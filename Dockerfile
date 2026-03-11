# ---- Build Stage ----
FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN apk add --no-cache maven && \
    mvn clean package -DskipTests -q

# ---- Runtime Stage ----
FROM eclipse-temurin:17-jre-alpine AS runtime

LABEL maintainer="SmartAPI Gateway"
LABEL version="1.0.0"
LABEL description="Self-documenting API Gateway with LLM-powered traffic analysis"

RUN addgroup -S gateway && adduser -S gateway -G gateway

WORKDIR /app

COPY --from=build /app/target/smart-api-gateway-1.0.0.jar app.jar

RUN chown -R gateway:gateway /app

USER gateway

EXPOSE 8080

ENV JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC -XX:MaxGCPauseMillis=200"

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
