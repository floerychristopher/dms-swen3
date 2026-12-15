package at.technikum.dms.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecovererWithConfirms;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {
    public static final String DOCUMENT_CREATED_QUEUE = "document.created";
    /** Muss mit dem Queue-Namen in den Workern übereinstimmen. */
    public static final String SUMMARY_QUEUE = "document.summary";
    public static final String SUMMARY_FAILED_QUEUE = "document.summary.failed";

    @Bean
    public Queue summaryQueue() {
        return new Queue(SUMMARY_QUEUE, true);
    }

    @Bean
    public Queue summaryFailedQueue() {
        return new Queue(SUMMARY_FAILED_QUEUE, true);
    }

    /** Ergebnisse aufheben, die auch nach allen Wiederholungen nicht gespeichert werden konnten. */
    @Bean
    public MessageRecoverer summaryFailureRecoverer(RabbitTemplate rabbitTemplate) {
        return new RepublishMessageRecovererWithConfirms(rabbitTemplate, "", SUMMARY_FAILED_QUEUE,
                CachingConnectionFactory.ConfirmType.CORRELATED);
    }

    @Bean
    public Queue documentCreatedQueue() {
        return new Queue(DOCUMENT_CREATED_QUEUE, true);
    }

    /** Nachrichten als JSON statt Java-Serialisierung/Text; wird von Spring Boot automatisch im RabbitTemplate verwendet. */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
