package at.technikum.ocrworker.messaging;

import at.technikum.ocrworker.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecovererWithConfirms;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Nach dem letzten erfolglosen OCR-Versuch: Nachricht aufheben und dem REST-Server melden, dass es
 * keine Zusammenfassung geben wird. Sonst würde das Dokument für immer auf PENDING stehen.
 */
@Component
public class OcrFailureRecoverer implements MessageRecoverer {
    private static final Logger log = LoggerFactory.getLogger(OcrFailureRecoverer.class);

    private final RabbitTemplate rabbitTemplate;
    private final MessageRecoverer failedQueue;
    private final JsonMapper jsonMapper;

    public OcrFailureRecoverer(RabbitTemplate rabbitTemplate, JsonMapper jsonMapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.failedQueue = new RepublishMessageRecovererWithConfirms(rabbitTemplate, "",
                RabbitMQConfig.OCR_FAILED_QUEUE, CachingConnectionFactory.ConfirmType.CORRELATED);
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        failedQueue.recover(message, cause);
        try {
            Long documentId = jsonMapper.readValue(message.getBody(), DocumentCreatedMessage.class).documentId();
            log.error("Giving up on OCR of document {} after all retries", documentId, cause);
            rabbitTemplate.convertAndSend("", RabbitMQConfig.SUMMARY_QUEUE, new SummaryFailed(documentId, "FAILED"));
        } catch (JacksonException ex) {
            log.error("Moved unreadable message to {}", RabbitMQConfig.OCR_FAILED_QUEUE, ex);
        }
    }

    /** Gleiches JSON wie SummaryResultMessage im GenAI-Worker und REST-Server. */
    record SummaryFailed(Long documentId, String status) {
    }
}
