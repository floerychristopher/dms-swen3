package at.technikum.indexingworker;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecovererWithConfirms;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {
    static final String INDEX_QUEUE = "document.ocr.completed";
    private static final String FAILED_QUEUE = "document.index.failed";

    @Bean
    Queue indexQueue() {
        return new Queue(INDEX_QUEUE, true);
    }

    @Bean
    Queue indexingFailedQueue() {
        return new Queue(FAILED_QUEUE, true);
    }

    @Bean
    MessageRecoverer indexingFailureRecoverer(RabbitTemplate rabbitTemplate) {
        return new RepublishMessageRecovererWithConfirms(rabbitTemplate, "", FAILED_QUEUE, ConfirmType.CORRELATED);
    }

    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
