package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.config.RabbitMQConfig;
import at.technikum.genaiworker.genai.GenAiRequestException;
import at.technikum.genaiworker.service.SummaryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** GenAI-Worker: erzeugt aus dem erkannten Text eine Zusammenfassung. */
@Component
public class OcrCompletedListener {
    private static final Logger log = LoggerFactory.getLogger(OcrCompletedListener.class);

    private final SummaryService summaryService;
    private final SummaryResultPublisher publisher;

    public OcrCompletedListener(SummaryService summaryService, SummaryResultPublisher publisher) {
        this.summaryService = summaryService;
        this.publisher = publisher;
    }

    /**
     * Dauerhafte Fehler (z.B. ungültiger API-Key) werden sofort als FAILED gemeldet. Alle anderen Exceptions
     * lösen eine Wiederholung aus; nach dem letzten Versuch übernimmt der {@link FailedMessageRecoverer}.
     */
    @RabbitListener(queues = RabbitMQConfig.GENAI_QUEUE)
    public void onOcrCompleted(OcrCompletedMessage message) {
        log.info("Received OCR result of document {} for summarization", message.documentId());
        try {
            String summary = summaryService.summarize(message.documentId(), message.text());
            publisher.publish(SummaryResultMessage.completed(message.documentId(), summary));
        } catch (GenAiRequestException ex) {
            log.error("Cannot summarize document {}: {}", message.documentId(), ex.getMessage());
            publisher.publish(SummaryResultMessage.failed(message.documentId()));
        }
    }
}
