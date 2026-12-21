# Build stage: compiles the jar. Tests are skipped here on purpose; run `mvn test` before you build the image.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -B -q -Dmaven.test.skip=true package

# Run stage: just a JRE and the jar, as an unprivileged user.
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home app
WORKDIR /app
COPY --from=build /app/target/portfolio-api-*.jar app.jar
USER app

# "prod" refuses to start without SPRING_DATASOURCE_URL (see application-prod.properties).
# Memory: measured on this app, the whole process needs about 290-345 MB even with a 128 MB heap, because the
# JVM's non-heap memory (class metadata, code cache, thread stacks) is roughly 170-200 MB on top of the heap.
# So the heap must be well under the container limit: at 50% a 512 MB container gets a 256 MB heap
# (about 450 MB in all), a 1 GB container gets 512 MB. At the usual 75% a 512 MB container would be
# killed by the host once the heap fills. SerialGC and small thread stacks keep the footprint down; this
# app is tiny and low-traffic, so the throughput they give up does not matter.
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+UseSerialGC -Xss512k"

# The app listens on $PORT when the platform sets it, otherwise 8080.
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
