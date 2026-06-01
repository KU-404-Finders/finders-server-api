# --- Build stage ---
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY gradlew settings.gradle build.gradle ./
COPY lombok.config ./
COPY gradle ./gradle
COPY finder-app ./finder-app
COPY finder-domain ./finder-domain
COPY finder-common ./finder-common
COPY finder-external ./finder-external

RUN chmod +x gradlew && ./gradlew :finder-app:bootJar -x test --no-daemon

# --- Run stage ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring
USER spring:spring

COPY --from=build /workspace/finder-app/build/libs/*-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
