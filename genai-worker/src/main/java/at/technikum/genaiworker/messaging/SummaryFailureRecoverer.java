package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.config.RabbitMQConfig;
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

/** Nach dem letzten erfolglosen Versuch: Nachricht aufheben und dem REST-Server den Fehler melden. */
@Component
public class SummaryFailureRecoverer implements MessageRecoverer {
    private static final Logger log = LoggerFactory.getLogger(SummaryFailureRecoverer.class);

    private final MessageRecoverer failedQueue;
    private final SummaryResultPublisher publisher;
    private final JsonMapper jsonMapper;

    public SummaryFailureRecoverer(RabbitTemplate rabbitTemplate, SummaryResultPublisher publisher,
                                   JsonMapper jsonMapper) {
        this.failedQueue = new RepublishMessageRecovererWithConfirms(rabbitTemplate, "",
                RabbitMQConfig.GENAI_FAILED_QUEUE, CachingConnectionFactory.ConfirmType.CORRELATED);
        this.publisher = publisher;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        failedQueue.recover(message, cause);
        try {
            Long documentId = jsonMapper.readValue(message.getBody(), OcrCompletedMessage.class).documentId();
            log.error("Giving up on summary of document {} after all retries", documentId, cause);
            publisher.publish(SummaryResultMessage.failed(documentId));
        } catch (JacksonException ex) {
            log.error("Moved unreadable message to {}", RabbitMQConfig.GENAI_FAILED_QUEUE, ex);
        }
    }
}
