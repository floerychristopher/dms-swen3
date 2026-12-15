package at.technikum.genaiworker.genai;

import at.technikum.genaiworker.config.GenAiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.stream.Collectors;

/** Service-Agent für die Google-Gemini-API (models.generateContent). */
@Component
public class GeminiClient {
    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);
    private static final int MAX_OUTPUT_TOKENS = 4096;
    private static final int MAX_ERROR_LENGTH = 500;

    private final RestClient restClient;
    private final GenAiProperties properties;

    public GeminiClient(RestClient.Builder genAiRestClientBuilder, GenAiProperties properties) {
        this.restClient = genAiRestClientBuilder.baseUrl(properties.baseUrl()).build();
        this.properties = properties;
        if (isApiKeyMissing()) {
            log.warn("GEMINI_API_KEY is not set. Summaries will be marked as failed.");
        } else {
            log.info("Using GenAI model {}", properties.model());
        }
    }

    /**
     * @throws GenAiRequestException     wenn eine Wiederholung nichts bringt
     * @throws GenAiUnavailableException wenn die API vorübergehend nicht verfügbar ist
     */
    public String generate(String instruction, String text) {
        if (isApiKeyMissing()) {
            throw new GenAiRequestException("GEMINI_API_KEY is not set");
        }
        return extractText(send(new Request(
                new Content(null, List.of(new Part(instruction))),
                List.of(new Content("user", List.of(new Part(text)))),
                new GenerationConfig(MAX_OUTPUT_TOKENS))));
    }

    private Response send(Request request) {
        try {
            return restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", properties.model())
                    // Key als Header statt in der URL, damit er in keinem Log auftaucht
                    .header("x-goog-api-key", properties.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(Response.class);
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            if (status.is5xxServerError() || status.value() == 429 || status.value() == 408) {
                throw new GenAiUnavailableException("Gemini API answered with HTTP " + status.value(), ex);
            }
            throw new GenAiRequestException("Gemini API rejected the request with HTTP " + status.value() + ": "
                    + abbreviate(ex.getResponseBodyAsString()));
        } catch (RestClientException ex) {
            throw new GenAiUnavailableException("Gemini API is not reachable", ex);
        }
    }

    private static String extractText(Response response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            String reason = response == null || response.promptFeedback() == null
                    ? "no candidates" : "blocked: " + response.promptFeedback().blockReason();
            throw new GenAiRequestException("Gemini returned no summary (" + reason + ")");
        }
        Candidate candidate = response.candidates().getFirst();
        // Alles außer STOP (z.B. SAFETY, MAX_TOKENS) bedeutet: keine oder eine abgeschnittene Antwort
        if (!"STOP".equals(candidate.finishReason())) {
            throw new GenAiRequestException("Gemini stopped with reason " + candidate.finishReason());
        }
        String text = candidate.content() == null || candidate.content().parts() == null ? ""
                : candidate.content().parts().stream().map(Part::text).filter(part -> part != null)
                        .collect(Collectors.joining()).strip();
        if (text.isEmpty()) {
            throw new GenAiRequestException("Gemini returned an empty summary");
        }
        return text;
    }

    private boolean isApiKeyMissing() {
        return properties.apiKey() == null || properties.apiKey().isBlank();
    }

    private static String abbreviate(String body) {
        String singleLine = body.replaceAll("\\s+", " ").strip();
        return singleLine.length() <= MAX_ERROR_LENGTH ? singleLine : singleLine.substring(0, MAX_ERROR_LENGTH);
    }

    // JSON-Struktur der Gemini-API (nur die verwendeten Felder)
    private record Request(Content systemInstruction, List<Content> contents, GenerationConfig generationConfig) {}

    private record Content(String role, List<Part> parts) {}

    private record Part(String text) {}

    private record GenerationConfig(int maxOutputTokens) {}

    private record Response(List<Candidate> candidates, PromptFeedback promptFeedback) {}

    private record Candidate(Content content, String finishReason) {}

    private record PromptFeedback(String blockReason) {}
}
