package at.technikum.genaiworker.indexing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class DocumentIndexTest {
    private static final String URL = "http://es.test/documents/_update/7?retry_on_conflict=3";

    private MockRestServiceServer server;
    private DocumentIndex index;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://es.test");
        server = MockRestServiceServer.bindTo(builder).build();
        index = new DocumentIndex(builder);
    }

    @Test
    void upsertsOnlyTheContent() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"doc": {"content": "Hello \\"World\\""}, "doc_as_upsert": true}
                        """))
                .andRespond(withSuccess("{\"result\": \"created\"}", MediaType.APPLICATION_JSON));

        index.indexContent(7L, "Hello \"World\"");

        server.verify();
    }

    @Test
    void reportsFailureSoThatTheMessageIsRetried() {
        server.expect(requestTo(URL)).andRespond(withServiceUnavailable());

        assertThatThrownBy(() -> index.indexContent(7L, "Hello")).isInstanceOf(DocumentIndexException.class)
                .hasMessageContaining("7");
    }
}
