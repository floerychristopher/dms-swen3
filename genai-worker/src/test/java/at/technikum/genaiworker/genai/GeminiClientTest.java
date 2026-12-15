package at.technikum.genaiworker.genai;

import at.technikum.genaiworker.config.GenAiProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Testet den Gemini-Client gegen einen simulierten HTTP-Server (kein API-Key nötig). */
class GeminiClientTest {
    private static final String URL = "https://gemini.test/v1beta/models/test-model:generateContent";

    private MockRestServiceServer server;
    private GeminiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GeminiClient(builder, properties("secret"));
    }

    private static GenAiProperties properties(String apiKey) {
        return new GenAiProperties("https://gemini.test", apiKey, "test-model",
                Duration.ofSeconds(1), Duration.ofSeconds(1), 1000);
    }

    @Test
    void sendsTextAndReturnsSummary() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "secret"))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("Summarize"))
                .andExpect(jsonPath("$.contents[0].role").value("user"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value("Hello World"))
                .andRespond(withSuccess("""
                        {"candidates": [{"content": {"role": "model", "parts": [{"text": "A "}, {"text": "greeting.\\n"}]},
                                         "finishReason": "STOP", "index": 0}],
                         "usageMetadata": {"totalTokenCount": 10}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.generate("Summarize", "Hello World")).isEqualTo("A greeting.");
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 429, 500, 503})
    void temporaryHttpErrorsAreRetryable(int status) {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiUnavailableException.class)
                .hasMessageContaining(Integer.toString(status));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void rejectedRequestsAreNotRetryable(int status) {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.valueOf(status)).body("API key not valid"));

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiRequestException.class)
                .hasMessageContaining("API key not valid");
    }

    @Test
    void networkErrorsAreRetryable() {
        server.expect(requestTo(URL)).andRespond(withException(new IOException("timeout")));

        assertThatThrownBy(() -> client.generate("Summarize", "Hello"))
                .isInstanceOf(GenAiUnavailableException.class);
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
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generate("Summarize", "Hello")).isInstanceOf(GenAiRequestException.class);
    }

    @Test
    void missingApiKeyFailsWithoutCallingTheApi() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer unused = MockRestServiceServer.bindTo(builder).build();

        assertThatThrownBy(() -> new GeminiClient(builder, properties("")).generate("Summarize", "Hello"))
                .isInstanceOf(GenAiRequestException.class)
                .hasMessageContaining("GEMINI_API_KEY");
        unused.verify();
    }
}
