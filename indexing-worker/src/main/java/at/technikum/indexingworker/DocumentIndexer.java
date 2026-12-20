package at.technikum.indexingworker;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.errors.ErrorResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

@Service
public class DocumentIndexer {
    private static final Logger log = LoggerFactory.getLogger(DocumentIndexer.class);
    private static final String BUCKET = "documents";
    private static final String OCR_PREFIX = "ocr/";
    private static final String TEXT_SUFFIX = ".txt";

    private final MinioClient storage;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final URI index;

    public DocumentIndexer(@Value("${dms.storage.url}") String storageUrl,
                           @Value("${dms.storage.access-key}") String accessKey,
                           @Value("${dms.storage.secret-key}") String secretKey,
                           @Value("${dms.elasticsearch.url}") String elasticsearchUrl) {
        storage = MinioClient.builder().endpoint(storageUrl).credentials(accessKey, secretKey).build();
        storage.setTimeout(5000, 30000, 30000);
        index = URI.create(elasticsearchUrl).resolve("/dms-ocr/_doc/");
    }

    public void index(String storageKey) throws Exception {
        if (storageKey == null || !storageKey.matches("[a-f0-9-]{36}\\.pdf")) {
            throw new IllegalArgumentException("Invalid PDF storage key");
        }

        String content;
        try (var text = storage.getObject(GetObjectArgs.builder()
                .bucket(BUCKET).object(OCR_PREFIX + storageKey + TEXT_SUFFIX).build())) {
            content = new String(text.readAllBytes(), StandardCharsets.UTF_8);
        } catch (ErrorResponseException ex) {
            if ("NoSuchKey".equals(ex.errorResponse().code()) || "NoSuchBucket".equals(ex.errorResponse().code())) {
                log.info("Skipping indexing because OCR text for {} is missing", storageKey);
                return;
            }
            throw ex;
        }

        // A stable Elasticsearch ID makes redelivery and backfill safe.
        var request = HttpRequest.newBuilder(index.resolve(storageKey + "?refresh=wait_for"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("content", content))))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Elasticsearch returned HTTP " + response.statusCode() + " while indexing " + storageKey);
        }
        log.info("Indexed OCR text for {}", storageKey);
    }

    @EventListener(ApplicationReadyEvent.class)
    void indexExistingResults() {
        try {
            if (!storage.bucketExists(BucketExistsArgs.builder().bucket(BUCKET).build())) {
                return;
            }
            var objects = storage.listObjects(ListObjectsArgs.builder()
                    .bucket(BUCKET).prefix(OCR_PREFIX).recursive(true).build());
            for (var object : objects) {
                String name = object.get().objectName();
                if (name.endsWith(".pdf" + TEXT_SUFFIX)) {
                    String key = name.substring(OCR_PREFIX.length(), name.length() - TEXT_SUFFIX.length());
                    try {
                        index(key);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception ex) {
                        log.warn("Could not index existing OCR result {}", name, ex);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Could not list existing OCR results", ex);
        }
    }
}
