# Stage 1: Build
FROM gradle:8.10-jdk21 AS build

WORKDIR /app

# Copy gradle files first for layer caching
COPY build.gradle.kts settings.gradle.kts gradle.properties ./
COPY gradle ./gradle

# Download dependencies (cached layer)
RUN gradle dependencies --no-daemon || true

# Copy source and build
COPY src ./src
RUN gradle shadowJar --no-daemon -x test

# Stage 2: Runtime
FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

# Copy fat JAR from build stage
COPY --from=build /app/build/libs/wavelength-backend-all.jar ./app.jar

# Non-root user for security
RUN useradd -r -s /bin/false appuser
USER appuser

EXPOSE 8080

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
