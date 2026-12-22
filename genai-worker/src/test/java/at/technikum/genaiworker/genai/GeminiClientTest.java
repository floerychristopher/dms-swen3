package at.technikum.genaiworker.genai;

import at.technikum.genaiworker.config.GenAiConfig;
import at.technikum.genaiworker.config.GenAiProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Testet den Gemini-Client samt Spring-AI-Konfiguration gegen einen lokalen HTTP-Server (kein API-Key nötig). */
class GeminiClientTest {
    private record ReceivedRequest(String method, String path, String apiKey, String body) {}

    private final List<ReceivedRequest> requests = new CopyOnWriteArrayList<>();
    private final CountDownLatch testFinished = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private HttpServer server;
    private GeminiClient client;
    private int responseStatus = 200;
    private String responseBody = "{}";
    private boolean serverHangs;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            try (exchange) {
                requests.add(new ReceivedRequest(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                        exchange.getRequestHeaders().getFirst("x-goog-api-key"),
                        new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                if (serverHangs) {
                    awaitTestEnd();
                    return;
                }
                byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(responseStatus, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        client = client("secret");
    }

    @AfterEach
    void tearDown() {
        testFinished.countDown();
        server.stop(0);
        executor.close();
    }

    private void awaitTestEnd() {
        try {
            testFinished.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private GeminiClient client(String apiKey) {
        var properties = new GenAiProperties("http://127.0.0.1:" + server.getAddress().getPort(), apiKey,
                "test-model", Duration.ofSeconds(1), Duration.ofSeconds(1), 1000);
        return new GeminiClient(new GenAiConfig().chatModel(properties), properties);
    }

    @Test
    void sendsTextAndReturnsSummary() {
        responseBody = """
                {"candidates": [{"content": {"role": "model", "parts": [{"text": "A "}, {"text": "greeting.\\n"}]},
                                 "finishReason": "STOP", "index": 0}],
                 "usageMetadata": {"totalTokenCount": 10}}
                """;

        // Geschweifte Klammern im OCR-Text dürfen nicht als Template-Platzhalter gelten
        assertThat(client.generate("Summarize", "Hello {World}")).isEqualTo("A greeting.");

        assertThat(requests).hasSize(1);
        ReceivedRequest request = requests.getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1beta/models/test-model:generateContent");
        assertThat(request.apiKey()).isEqualTo("secret");
        JsonNode body = JsonMapper.shared().readTree(request.body());
        assertThat(body.at("/systemInstruction/parts/0/text").asString()).isEqualTo("Summarize");
        assertThat(body.at("/contents/0/role").asString()).isEqualTo("user");
        assertThat(body.at("/contents/0/parts/0/text").asString()).isEqualTo("Hello {World}");
        assertThat(body.at("/generationConfig")).isEqualTo(
                JsonMapper.shared().readTree("{\"maxOutputTokens\": 4096, \"temperature\": 1.0, \"topP\": 0.95}"));
    }

    /**
     * Wiederholungen sind Aufgabe des RabbitMQ-Listeners, nicht von Spring AI oder SDK. Nur bei 408
     * sendet OkHttp die Anfrage von sich aus sofort ein zweites Mal.
     */
    @ParameterizedTest
    @ValueSource(ints = {408, 429, 500, 503})
    void temporaryHttpErrorsAreRetryable(int status) {
        responseStatus = status;

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiUnavailableException.class)
                .hasMessageContaining(Integer.toString(status));
        assertThat(requests).hasSize(status == 408 ? 2 : 1);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void rejectedRequestsAreNotRetryable(int status) {
        responseStatus = status;
        responseBody = """
                {"error": {"code": %d, "message": "API key not valid", "status": "INVALID_ARGUMENT"}}
                """.formatted(status);

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiRequestException.class)
                .hasMessageContaining(Integer.toString(status))
                .hasMessageContaining("API key not valid");
        assertThat(requests).hasSize(1);
    }

    @Test
    void networkErrorsAreRetryable() {
        server.stop(0);

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiUnavailableException.class);
    }

    @Test
    void timeoutsAreRetryable() {
        serverHangs = true;

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiUnavailableException.class);
        assertThat(requests).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"promptFeedback\": {\"blockReason\": \"SAFETY\"}}",
            "{\"candidates\": [{\"finishReason\": \"SAFETY\"}]}",
            "{\"candidates\": [{\"content\": {\"parts\": [{\"text\": \"Cut o\"}]}, \"finishReason\": \"MAX_TOKENS\"}]}",
            "{\"candidates\": [{\"content\": {\"parts\": [{\"text\": \" \"}]}, \"finishReason\": \"STOP\"}]}"
    })
    void unusableAnswersAreNotRetryable(String body) {
        responseBody = body;

        assertThatThrownBy(() -> client.generate("Summarize", "Hello")).isInstanceOf(GenAiRequestException.class);
    }

    @Test
    void missingApiKeyFailsWithoutCallingTheApi() {
        assertThatThrownBy(() -> client("").generate("Summarize", "Hello"))
                .isInstanceOf(GenAiRequestException.class)
                .hasMessageContaining("GEMINI_API_KEY");
        assertThat(requests).isEmpty();
    }
}
