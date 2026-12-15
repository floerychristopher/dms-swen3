package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.config.RabbitMQConfig;
import at.technikum.genaiworker.indexing.DocumentIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Indexing-Worker: hat eine eigene Queue, damit die Suche auch dann funktioniert, wenn Gemini ausfällt. */
@Component
public class IndexingListener {
    private static final Logger log = LoggerFactory.getLogger(IndexingListener.class);

    private final DocumentIndex documentIndex;

    public IndexingListener(DocumentIndex documentIndex) {
        this.documentIndex = documentIndex;
    }

    @RabbitListener(queues = RabbitMQConfig.INDEXING_QUEUE)
    public void onOcrCompleted(OcrCompletedMessage message) {
        log.info("Received OCR result of document {} for indexing", message.documentId());
        documentIndex.indexContent(message.documentId(), message.text());
    }
}
