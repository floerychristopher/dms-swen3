package at.technikum.genaiworker.genai;

import at.technikum.genaiworker.config.GenAiProperties;
import com.google.genai.errors.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

/** Service-Agent für Google Gemini über das ChatModel von Spring AI. */
@Component
public class GeminiClient {
    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);
    private static final int MAX_ERROR_LENGTH = 500;

    private final ChatModel chatModel;
    private final GenAiProperties properties;

    public GeminiClient(ChatModel chatModel, GenAiProperties properties) {
        this.chatModel = chatModel;
        this.properties = properties;
        if (properties.isApiKeyMissing()) {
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
        if (properties.isApiKeyMissing()) {
            throw new GenAiRequestException("GEMINI_API_KEY is not set");
        }
        return extractText(send(new Prompt(new SystemMessage(instruction), new UserMessage(text))));
    }

    private ChatResponse send(Prompt prompt) {
        try {
            return chatModel.call(prompt);
        } catch (RuntimeException ex) {
            ApiException apiError = findApiException(ex);
            if (apiError == null) {
                throw new GenAiUnavailableException("Gemini API is not reachable", ex);
            }
            int status = apiError.code();
            if (status >= 500 || status == 429 || status == 408) {
                throw new GenAiUnavailableException("Gemini API answered with HTTP " + status, ex);
            }
            throw new GenAiRequestException("Gemini API rejected the request with HTTP " + status + ": "
                    + abbreviate(apiError.getMessage()));
        }
    }

    /** Spring AI verpackt die Fehler des Google-SDK in eine allgemeine RuntimeException. */
    private static ApiException findApiException(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiException apiException) {
                return apiException;
            }
        }
        return null;
    }

    private static String extractText(ChatResponse response) {
        Generation generation = response == null ? null : response.getResult();
        if (generation == null) {
            throw new GenAiRequestException("Gemini returned no summary (no candidates, prompt may be blocked)");
        }
        // Alles außer STOP (z.B. SAFETY, MAX_TOKENS) bedeutet: keine oder eine abgeschnittene Antwort
        String finishReason = generation.getMetadata().getFinishReason();
        if (!"STOP".equals(finishReason)) {
            throw new GenAiRequestException("Gemini stopped with reason " + finishReason);
        }
        String text = generation.getOutput().getText();
        if (text == null || text.isBlank()) {
            throw new GenAiRequestException("Gemini returned an empty summary");
        }
        return text.strip();
    }

    private static String abbreviate(String body) {
        String singleLine = body.replaceAll("\\s+", " ").strip();
        return singleLine.length() <= MAX_ERROR_LENGTH ? singleLine : singleLine.substring(0, MAX_ERROR_LENGTH);
    }
}
