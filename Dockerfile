# Stage 1: Build the Ingestion microservice
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /app

COPY pom.xml settings.xml ./
RUN mvn -s settings.xml dependency:go-offline -B

COPY src ./src
RUN mvn -s settings.xml clean package -DskipTests

# Stage 2: Minimal runtime image for Cloud Run
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser:appgroup

COPY --from=builder /app/target/stars-pricing-ingestion-*.jar app.jar

EXPOSE 8081

ENV JAVA_OPTS="-XX:+UseZGC -XX:+ZGenerational -XX:MaxRAMPercentage=75.0"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -Dserver.port=${PORT:-8080} -jar app.jar"]
