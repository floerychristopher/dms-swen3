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

/**
 * Nach dem letzten erfolglosen Versuch: Nachricht in der passenden Fehler-Queue aufheben. Bei einer
 * Zusammenfassung erfährt zusätzlich der REST-Server, dass es keine geben wird.
 */
@Component
public class FailedMessageRecoverer implements MessageRecoverer {
    private static final Logger log = LoggerFactory.getLogger(FailedMessageRecoverer.class);

    private final MessageRecoverer genAiFailedQueue;
    private final MessageRecoverer indexingFailedQueue;
    private final SummaryResultPublisher publisher;
    private final JsonMapper jsonMapper;

    public FailedMessageRecoverer(RabbitTemplate rabbitTemplate, SummaryResultPublisher publisher,
                                   JsonMapper jsonMapper) {
        this.genAiFailedQueue = recoverTo(rabbitTemplate, RabbitMQConfig.GENAI_FAILED_QUEUE);
        this.indexingFailedQueue = recoverTo(rabbitTemplate, RabbitMQConfig.INDEXING_FAILED_QUEUE);
        this.publisher = publisher;
        this.jsonMapper = jsonMapper;
    }

    private static MessageRecoverer recoverTo(RabbitTemplate rabbitTemplate, String queue) {
        return new RepublishMessageRecovererWithConfirms(rabbitTemplate, "", queue,
                CachingConnectionFactory.ConfirmType.CORRELATED);
    }

    @Override
    public void recover(Message message, Throwable cause) {
        if (RabbitMQConfig.INDEXING_QUEUE.equals(message.getMessageProperties().getConsumerQueue())) {
            log.error("Giving up on indexing. Moving message to {}", RabbitMQConfig.INDEXING_FAILED_QUEUE, cause);
            indexingFailedQueue.recover(message, cause);
            return;
        }
        genAiFailedQueue.recover(message, cause);
        try {
            Long documentId = jsonMapper.readValue(message.getBody(), OcrCompletedMessage.class).documentId();
            log.error("Giving up on summary of document {} after all retries", documentId, cause);
            publisher.publish(SummaryResultMessage.failed(documentId));
        } catch (JacksonException ex) {
            log.error("Moved unreadable message to {}", RabbitMQConfig.GENAI_FAILED_QUEUE, ex);
        }
    }
}
