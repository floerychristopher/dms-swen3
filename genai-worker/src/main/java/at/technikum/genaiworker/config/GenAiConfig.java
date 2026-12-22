package at.technikum.genaiworker.config;

import com.google.genai.Client;
import com.google.genai.types.ClientOptions;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import okhttp3.OkHttpClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;

/** Spring-AI-Anbindung an Google Gemini. */
@Configuration
public class GenAiConfig {
    private static final int MAX_OUTPUT_TOKENS = 4096;

    @Bean
    public ChatModel chatModel(GenAiProperties properties) {
        return GoogleGenAiChatModel.builder()
                .genAiClient(geminiSdkClient(properties))
                .options(GoogleGenAiChatOptions.builder()
                        .model(properties.model())
                        .maxOutputTokens(MAX_OUTPUT_TOKENS)
                        // Standardwerte von Gemini. Ohne Angabe würde Spring AI 0.7 und 1.0 senden.
                        .temperature(1.0)
                        .topP(0.95)
                        .build())
                // Wiederholungen übernimmt allein der RabbitMQ-Listener (siehe application.yaml)
                .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0)))
                .build();
    }

    private static Client geminiSdkClient(GenAiProperties properties) {
        OkHttpClient httpClient = new OkHttpClient.Builder()
                .connectTimeout(properties.connectTimeout())
                .readTimeout(properties.readTimeout())
                .build();
        return Client.builder()
                // Das SDK verlangt einen Key. Fehlt er, startet der Worker trotzdem (für das Indexing)
                // und der GeminiClient lehnt jede Anfrage ab, bevor sie gesendet wird.
                .apiKey(properties.isApiKeyMissing() ? "not-configured" : properties.apiKey())
                .vertexAI(false)
                .httpOptions(HttpOptions.builder()
                        .baseUrl(properties.baseUrl())
                        .apiVersion("v1beta")
                        // Auch das SDK würde sonst selbst bis zu fünfmal wiederholen
                        .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                        .build())
                .clientOptions(ClientOptions.builder().customHttpClient(httpClient).build())
                .build();
    }
}
