package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** Schickt das Ergebnis an den REST-Server, der es in der Datenbank speichert. */
@Component
public class SummaryResultPublisher {
    private static final Logger log = LoggerFactory.getLogger(SummaryResultPublisher.class);
    private static final int CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;

    public SummaryResultPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(SummaryResultMessage message) {
        try {
            CorrelationData correlation = new CorrelationData();
            rabbitTemplate.convertAndSend("", RabbitMQConfig.SUMMARY_QUEUE, message, correlation);
            var confirmation = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!confirmation.ack() || correlation.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ did not accept or route the message");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SummaryMessagingException("Interrupted while publishing summary of document "
                    + message.documentId(), ex);
        } catch (Exception ex) {
            throw new SummaryMessagingException("Could not publish summary of document " + message.documentId(), ex);
        }
        log.info("Published summary result for document {} (status: {})", message.documentId(), message.status());
    }
}
