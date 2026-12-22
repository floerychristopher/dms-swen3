package at.technikum.batchworker;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.LocalTime;
import java.time.ZoneId;

/** Einstellungen des Imports (batch.* in application.yaml, gesetzt über BATCH_*-Umgebungsvariablen). */
@ConfigurationProperties("batch")
public record BatchProperties(Path inputDir, Path archiveDir, String filenameGlob, LocalTime runTime, ZoneId timeZone) {
}
