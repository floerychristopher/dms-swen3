package at.technikum.dms.search;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** Testet die Elasticsearch-Anbindung gegen einen simulierten HTTP-Server. */
class DocumentSearchIndexTest {
    private static final String SEARCH_URL = "http://es.test/documents/_search?ignore_unavailable=true";
    private static final String UPDATE_URL = "http://es.test/documents/_update/7?retry_on_conflict=3";
    private static final String DOCUMENT_URL = "http://es.test/documents/_doc/7";

    private MockRestServiceServer server;
    private DocumentSearchIndex index;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://es.test");
        server = MockRestServiceServer.bindTo(builder).build();
        index = new DocumentSearchIndex(builder);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static void commit() {
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
    }

    @Test
    void search_returnsIdsInOrderOfRelevance() {
        server.expect(requestTo(SEARCH_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.query.multi_match.query").value("Helo"))
                .andExpect(jsonPath("$.query.multi_match.fuzziness").value("AUTO"))
                .andRespond(withSuccess("""
                        {"took": 1, "hits": {"total": {"value": 2}, "hits": [
                            {"_index": "documents", "_id": "9", "_score": 2.0}, {"_id": "3", "_score": 1.0}]}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(index.search("Helo")).containsExactly(9L, 3L);
    }

    @Test
    void search_reportsUnavailableElasticsearch() {
        server.expect(requestTo(SEARCH_URL)).andRespond(withServiceUnavailable());

        assertThatThrownBy(() -> index.search("Hello")).isInstanceOf(DocumentSearchException.class);
    }

    @Test
    void update_isSentOnlyAfterCommit() {
        server.expect(requestTo(UPDATE_URL))
                .andExpect(content().json("""
                        {"doc": {"title": "Invoice", "description": null}, "doc_as_upsert": true}
                        """))
                .andRespond(withSuccess());

        index.updateAfterCommit(7L, "Invoice", null);
        assertThatThrownBy(server::verify).isInstanceOf(AssertionError.class);

        commit();
        server.verify();
    }

    @Test
    void remove_ignoresDocumentsThatWereNeverIndexed() {
        server.expect(requestTo(DOCUMENT_URL)).andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        index.removeAfterCommit(7L);

        assertThatCode(DocumentSearchIndexTest::commit).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void failureAfterCommitDoesNotReachTheCaller() {
        server.expect(requestTo(UPDATE_URL)).andRespond(withServiceUnavailable());

        index.updateAfterCommit(7L, "Invoice", "Desc");

        assertThatCode(DocumentSearchIndexTest::commit).doesNotThrowAnyException();
    }
}
