FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app
COPY --chmod=755 ocr-worker/mvnw .
COPY ocr-worker/.mvn .mvn
COPY indexing-worker/pom.xml .
COPY indexing-worker/src ./src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B package

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --uid 1001 spring
USER spring
COPY --from=builder /app/target/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
