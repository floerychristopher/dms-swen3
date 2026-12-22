# ---------- Build-Stage: Maven kompiliert und paketiert den Worker ----------
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app

COPY --chmod=755 mvnw .
COPY .mvn .mvn
COPY pom.xml .

# Abhängigkeiten in eigenem Layer laden -> werden bei reinen Code-Änderungen aus dem Cache genommen
RUN ./mvnw -B -q dependency:go-offline

COPY src ./src
RUN ./mvnw -B package

# JAR entpacken: startet schneller und ist Voraussetzung für den AOT-Cache
RUN java -Djarmode=tools -jar target/*.jar extract --destination extracted --application-filename app.jar

# ---------- Run-Stage: Worker mit PDF-Renderer und OCR ----------
FROM eclipse-temurin:25-jre
WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends poppler-utils tesseract-ocr tesseract-ocr-deu tesseract-ocr-eng \
    && rm -rf /var/lib/apt/lists/*

# Nicht als root laufen
RUN useradd --system --uid 1001 spring && chown spring /app
USER spring

COPY --from=builder --chown=spring /app/extracted/ ./

# Probestart ohne Verbindung nach außen (endet vor dem Start der Listener): Java merkt sich die geladenen
# Klassen in app.aot und startet damit deutlich schneller
RUN java -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh -jar app.jar

ENTRYPOINT ["java", "-XX:AOTCache=app.aot", "-jar", "app.jar"]
