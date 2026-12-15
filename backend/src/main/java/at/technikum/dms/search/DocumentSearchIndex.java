package at.technikum.dms.search;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service-Agent für Elasticsearch. Der REST-Server sucht und pflegt Titel und Beschreibung;
 * den Textinhalt ("content") schreibt der GenAI-Worker nach der Texterkennung.
 */
@Slf4j
@Component
public class DocumentSearchIndex {
    private static final int MAX_RESULTS = 50;

    private final RestClient restClient;

    public DocumentSearchIndex(RestClient.Builder elasticsearchRestClientBuilder) {
        this.restClient = elasticsearchRestClientBuilder.build();
    }

    /** Volltextsuche, die auch kleine Tippfehler findet. Liefert Dokument-IDs, beste Treffer zuerst. */
    public List<Long> search(String query) {
        Map<String, Object> body = Map.of(
                "size", MAX_RESULTS,
                "_source", false,
                "query", Map.of("multi_match", Map.of(
                        "query", query,
                        "fields", List.of("title^2", "description", "content"),
                        "fuzziness", "AUTO")));
        try {
            // ignore_unavailable: vor dem ersten Dokument gibt es den Index noch nicht
            SearchResponse response = restClient.post()
                    .uri("/documents/_search?ignore_unavailable=true")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(SearchResponse.class);
            if (response == null || response.hits() == null) {
                return List.of();
            }
            return response.hits().hits().stream().map(hit -> Long.valueOf(hit._id())).toList();
        } catch (RestClientException ex) {
            throw new DocumentSearchException("Search failed", ex);
        }
    }

    public void updateAfterCommit(Long documentId, String title, String description) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("title", title);
        fields.put("description", description);
        afterCommit("index", documentId, () -> restClient.post()
                .uri("/documents/_update/{id}?retry_on_conflict=3", documentId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("doc", fields, "doc_as_upsert", true))
                .retrieve()
                .toBodilessEntity());
    }

    public void removeAfterCommit(Long documentId) {
        afterCommit("remove", documentId, () -> {
            try {
                restClient.delete().uri("/documents/_doc/{id}", documentId).retrieve().toBodilessEntity();
            } catch (HttpClientErrorException.NotFound ex) {
                log.debug("Document {} was not indexed", documentId);
            }
        });
    }

    /** PostgreSQL ist führend: ein Ausfall von Elasticsearch darf Speichern und Löschen nicht verhindern. */
    private static void afterCommit(String action, Long documentId, Runnable request) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    request.run();
                } catch (RestClientException ex) {
                    log.error("Could not {} document {} in Elasticsearch", action, documentId, ex);
                }
            }
        });
    }

    // JSON-Struktur der Antwort (nur die verwendeten Felder)
    private record SearchResponse(Hits hits) {}

    private record Hits(List<Hit> hits) {}

    private record Hit(String _id) {}
}
