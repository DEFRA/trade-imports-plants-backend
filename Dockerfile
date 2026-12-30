# Multi-stage Dockerfile for Trade Imports Plants Backend

################################################################################
# Base image for every stage. Keep its major in step with .java-version
# and <java.version> in pom.xml.
# Dependabot moves the tag here, the only image line it reads in this file.
################################################################################
FROM amazoncorretto:27.0.1-alpine3.24 AS corretto

################################################################################
# Stage 1: Build
# - Full JDK for compilation, Maven from the wrapper
# - Create executable JAR
################################################################################
FROM corretto AS build

WORKDIR /build

# Copy the wrapper and pom.xml first for dependency caching
COPY mvnw pom.xml ./
COPY .mvn ./.mvn

# Download dependencies (cached layer if pom.xml unchanged)
RUN ./mvnw dependency:go-offline -B

# Copy source code
COPY src ./src
COPY config ./config

# Build without running tests
# Tests are run separately in CI/CD pipeline and locally
# (Testcontainers requires Docker, which isn't available inside Docker build)
RUN ./mvnw clean package -DskipTests -B

################################################################################
# Stage 2: Development (run pre-built JAR)
# - Includes development tools
# - For local development with docker compose
################################################################################
FROM corretto AS development

WORKDIR /app

# UTC container clock — the JVM inherits it as ZoneId.systemDefault()
ENV TZ=UTC

# Install curl and bash for development
RUN apk add --no-cache curl bash

# Copy JAR from build stage
COPY --from=build /build/target/*.jar app.jar

# Non-root user
USER nobody

# Default port (configurable via PORT env var)
EXPOSE 8091

# Health check (for local docker run)
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD curl -f http://localhost:8091/health || exit 1

# Start application
ENTRYPOINT ["java", "-jar", "app.jar"]

################################################################################
# Stage 3: Dev-run (Maven source mount)
# - Maven wrapper present; no pre-built JAR
# - Mount src/ from host; docker/dev-run.sh recompiles on save and Spring Boot
#   DevTools restarts the running context, so .java edits hot-reload with no
#   image rebuild or container bounce
# - Usage: tim docker dev
################################################################################
FROM corretto AS dev-run

WORKDIR /app

# UTC container clock — the JVM inherits it as ZoneId.systemDefault()
ENV TZ=UTC

# curl for healthcheck; bash for the dev-run entrypoint
RUN apk add --no-cache curl bash

# Reuse the fully-warmed Maven cache and the wrapper's Maven from the build
# stage. mvn clean package downloads every dependency the build needs,
# including those dependency:go-offline misses.
COPY --from=build /root/.m2 /root/.m2
COPY mvnw pom.xml ./
COPY .mvn ./.mvn

# Source is volume-mounted at runtime; copy here only so the image builds
COPY src ./src
COPY config ./config

# Hot-reload entrypoint: mtime-poll compile loop + `./mvnw spring-boot:run`
COPY docker/dev-run.sh /usr/local/bin/dev-run.sh
RUN chmod +x /usr/local/bin/dev-run.sh

EXPOSE 8091

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=5 \
  CMD curl -f http://localhost:8091/health || exit 1

CMD ["dev-run.sh"]

################################################################################
# Stage 4: Production
# - Minimal runtime image
# - Meets all CDP platform requirements
################################################################################
FROM corretto AS production

WORKDIR /app

# UTC container clock — the JVM inherits it as ZoneId.systemDefault()
ENV TZ=UTC

# CDP PLATFORM REQUIREMENTS:
# - curl: Required for ECS healthcheck (curl -f http://localhost:8091/health || exit 1)
# - shell: Required for CMD-SHELL healthcheck (/bin/sh -c)
RUN apk add --no-cache curl

# Copy JAR from build stage
COPY --from=build /build/target/*.jar app.jar

# Non-root user (CDP security requirement)
USER nobody

# Port 8091 (CDP platform standard)
EXPOSE 8091

# Health check configuration
# Note: ECS configures this at platform level, but including for local testing
# ECS uses: ["CMD-SHELL", "curl -f http://localhost:8091/health || exit 1"]
# - Interval: 30 seconds
# - Timeout: 5 seconds
# - Retries: 3 (max 95 seconds before restart)
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD curl -f http://localhost:8091/health || exit 1

# ENTRYPOINT with no parameters (CDP requirement)
# ECS doesn't support runtime arguments
ENTRYPOINT ["java", "-jar", "app.jar"]
