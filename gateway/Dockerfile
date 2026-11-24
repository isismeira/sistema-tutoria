# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- runtime ----
FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home tutoria
WORKDIR /app
COPY --from=build /build/target/gateway-*.jar app.jar
USER tutoria
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
