# Stage 1: Build the Ingestion microservice
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /app

COPY pom.xml settings.xml* ./
COPY src ./src
RUN mvn -s settings.xml clean package -DskipTests 2>/dev/null || mvn clean package -DskipTests
RUN find /app/target -maxdepth 1 -name "*.jar" ! -name "*.original" -exec cp {} /app/app.jar \;

# Stage 2: Minimal runtime image for Cloud Run
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
COPY --from=builder --chown=appuser:appgroup /app/app.jar /app/app.jar

USER appuser:appgroup

EXPOSE 8081

ENV JAVA_OPTS="-XX:+UseZGC -XX:+ZGenerational -XX:MaxRAMPercentage=75.0"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -Dserver.port=${PORT:-8080} -jar /app/app.jar"]
