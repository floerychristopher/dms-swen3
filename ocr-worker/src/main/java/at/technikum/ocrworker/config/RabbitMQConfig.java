package at.technikum.ocrworker.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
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
    /** Müssen mit den Queue-Namen im GenAI-Worker übereinstimmen. */
    public static final String GENAI_QUEUE = "document.genai";
    public static final String INDEXING_QUEUE = "document.indexing";
    /** Muss mit dem Queue-Namen im REST-Server übereinstimmen. */
    public static final String SUMMARY_QUEUE = "document.summary";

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
    public Queue indexingQueue() {
        return new Queue(INDEXING_QUEUE, true);
    }

    @Bean
    public Binding indexingBinding(Queue indexingQueue, FanoutExchange ocrCompletedExchange) {
        return BindingBuilder.bind(indexingQueue).to(ocrCompletedExchange);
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
    public Queue summaryQueue() {
        return new Queue(SUMMARY_QUEUE, true);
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
