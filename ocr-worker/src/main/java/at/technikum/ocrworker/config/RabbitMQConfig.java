package at.technikum.ocrworker.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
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
    /** Muss mit dem Queue-Namen im REST-Server übereinstimmen. */
    public static final String DOCUMENT_CREATED_QUEUE = "document.created";
    public static final String OCR_FAILED_QUEUE = "document.ocr.failed";
    /** Fanout: jeder Worker bindet seine eigene Queue und bekommt jedes OCR-Ergebnis. */
    public static final String OCR_COMPLETED_EXCHANGE = "document.ocr.completed";
    /** Muss mit dem Queue-Namen im GenAI-Worker übereinstimmen. */
    public static final String GENAI_QUEUE = "document.genai";

    @Bean
    public FanoutExchange ocrCompletedExchange() {
        return new FanoutExchange(OCR_COMPLETED_EXCHANGE);
    }

    /** Auch hier deklariert, damit kein Ergebnis verloren geht, wenn der GenAI-Worker später startet. */
    @Bean
    public Queue genAiQueue() {
        return new Queue(GENAI_QUEUE, true);
    }

    @Bean
    public Binding genAiBinding(Queue genAiQueue, FanoutExchange ocrCompletedExchange) {
        return BindingBuilder.bind(genAiQueue).to(ocrCompletedExchange);
    }

    @Bean
    public Queue ocrFailedQueue() {
        return new Queue(OCR_FAILED_QUEUE, true);
    }

    @Bean
    public MessageRecoverer ocrFailureRecoverer(RabbitTemplate rabbitTemplate) {
        return new RepublishMessageRecovererWithConfirms(rabbitTemplate, "", OCR_FAILED_QUEUE,
                CachingConnectionFactory.ConfirmType.CORRELATED);
    }

    /** Queue auch hier deklarieren, damit die Startreihenfolge von Backend und Worker egal ist. */
    @Bean
    public Queue documentCreatedQueue() {
        return new Queue(DOCUMENT_CREATED_QUEUE, true);
    }

    /** JSON-Nachrichten in Java-Objekte umwandeln (Zieltyp = Parameter der @RabbitListener-Methode). */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
