package at.technikum.genaiworker.indexing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

/** Service-Agent für Elasticsearch: macht den erkannten Text eines Dokuments durchsuchbar. */
@Component
public class DocumentIndex {
    private static final Logger log = LoggerFactory.getLogger(DocumentIndex.class);

    private final RestClient restClient;

    public DocumentIndex(RestClient.Builder elasticsearchRestClientBuilder) {
        this.restClient = elasticsearchRestClientBuilder.build();
    }

    /**
     * Schreibt nur das Feld "content". Titel und Beschreibung pflegt der REST-Server im selben
     * Elasticsearch-Dokument; durch doc_as_upsert ist egal, wer zuerst schreibt.
     */
    public void indexContent(Long documentId, String content) {
        try {
            restClient.post()
                    .uri("/documents/_update/{id}?retry_on_conflict=3", documentId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("doc", Map.of("content", content), "doc_as_upsert", true))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new DocumentIndexException("Could not index document " + documentId, ex);
        }
        log.info("Indexed document {} ({} characters)", documentId, content.length());
    }
}
