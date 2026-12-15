package at.technikum.ocrworker.messaging;

import at.technikum.ocrworker.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** Meldet fertige OCR-Ergebnisse an alle interessierten Worker (siehe Queues in RabbitMQConfig). */
@Component
public class OcrCompletedPublisher {
    private static final Logger log = LoggerFactory.getLogger(OcrCompletedPublisher.class);
    private static final int CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;

    public OcrCompletedPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /** Wartet auf die Bestätigung des Brokers, damit kein OCR-Ergebnis unbemerkt verloren geht. */
    public void publish(OcrCompletedMessage message) {
        try {
            CorrelationData correlation = new CorrelationData();
            rabbitTemplate.convertAndSend(RabbitMQConfig.OCR_COMPLETED_EXCHANGE, "", message, correlation);
            var confirmation = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!confirmation.ack() || correlation.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ did not accept or route the message");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new OcrMessagingException("Interrupted while publishing OCR result of document "
                    + message.documentId(), ex);
        } catch (Exception ex) {
            throw new OcrMessagingException("Could not publish OCR result of document " + message.documentId(), ex);
        }
        log.info("Published OCR result of document {} ({} characters)", message.documentId(), message.text().length());
    }
}
