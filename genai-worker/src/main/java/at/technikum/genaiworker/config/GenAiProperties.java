package at.technikum.genaiworker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Einstellungen der GenAI-Anbindung (dms.genai.* in application.yaml). */
@ConfigurationProperties("dms.genai")
public record GenAiProperties(
        String baseUrl,
        String apiKey,
        String model,
        Duration connectTimeout,
        Duration readTimeout,
        int maxInputCharacters
) {
    /** Ohne den API-Key, damit er nie in einem Log landet. */
    @Override
    public String toString() {
        return "GenAiProperties[baseUrl=" + baseUrl + ", model=" + model + "]";
    }
}
