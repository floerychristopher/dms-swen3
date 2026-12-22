# ---------- Build-Stage: Maven kompiliert, testet und paketiert das Projekt ----------
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app

# Maven Wrapper und Config Dateien kopieren
COPY --chmod=755 mvnw .
COPY .mvn .mvn
COPY pom.xml .

# Abhängigkeiten in eigenem Layer laden -> werden bei reinen Code-Änderungen aus dem Cache genommen
RUN ./mvnw -B -q dependency:go-offline

# Source-Code kopieren
COPY src ./src

# App bauen inkl. Tests (laufen gegen H2, brauchen also keine Datenbank).
# Für schnelle lokale Builds: docker compose build --build-arg SKIP_TESTS=true
ARG SKIP_TESTS=false
RUN ./mvnw -B package -DskipTests=${SKIP_TESTS}

# JAR entpacken: startet schneller und ist Voraussetzung für den AOT-Cache
RUN java -Djarmode=tools -jar target/*.jar extract --destination extracted --application-filename app.jar

# ---------- Run-Stage: Nur fertiges JAR mit schlanker JRE ausführen ----------
FROM eclipse-temurin:25-jre
WORKDIR /app

# Nicht als root laufen
RUN useradd --system --uid 1001 spring && chown spring /app
USER spring

# Fertiges JAR aus Build Phase kopieren
COPY --from=builder --chown=spring /app/extracted/ ./

# Probestart ohne Verbindung nach außen (endet vor dem Start der Listener): Java merkt sich die geladenen
# Klassen in app.aot und startet damit deutlich schneller
RUN java -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh \
    -Dspring.jpa.hibernate.ddl-auto=none \
    -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -jar app.jar

EXPOSE 8081

ENTRYPOINT ["java", "-XX:AOTCache=app.aot", "-jar", "app.jar"]
