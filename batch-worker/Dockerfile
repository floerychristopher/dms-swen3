FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app
COPY --chmod=755 backend/mvnw .
COPY backend/.mvn .mvn
COPY batch-worker/pom.xml .
COPY batch-worker/src ./src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B package

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=builder /app/target/batch-worker-1.0.0.jar app.jar
COPY --from=builder /app/target/dependency lib
USER 1000:1000
ENTRYPOINT ["java", "-cp", "app.jar:lib/*", "at.technikum.batchworker.BatchApplication"]
