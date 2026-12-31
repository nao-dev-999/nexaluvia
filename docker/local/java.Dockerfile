FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY backend/gradle gradle
COPY backend/gradlew backend/settings.gradle backend/build.gradle ./
COPY backend/api api
COPY backend/batch batch
COPY backend/core core
RUN chmod +x gradlew && ./gradlew --no-daemon :api:bootJar :batch:bootJar :core:migrationDistribution

FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app
USER 1000:1000

FROM runtime AS api
COPY --from=build /src/api/build/libs/*-SNAPSHOT.jar /app/application.jar
ENTRYPOINT ["java", "-jar", "/app/application.jar"]

FROM runtime AS batch
COPY --from=build /src/batch/build/libs/*-SNAPSHOT.jar /app/application.jar
ENTRYPOINT ["java", "-jar", "/app/application.jar"]

FROM runtime AS migrate
COPY --from=build /src/core/build/migration-distribution/ /app/
ENTRYPOINT ["java", "-cp", "/app/classes:/app/lib/*", "com.nexaluvia.core.migration.MigrationMain"]
