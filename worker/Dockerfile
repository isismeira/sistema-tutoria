# syntax=docker/dockerfile:1

# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- runtime (sem EXPOSE: o worker nao abre porta) ----
FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home --uid 10001 worker
WORKDIR /app
COPY --from=build /build/target/worker.jar /app/worker.jar
USER worker
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/worker.jar"]
