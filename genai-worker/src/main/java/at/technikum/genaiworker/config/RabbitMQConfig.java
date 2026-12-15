package at.technikum.genaiworker.config;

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
    /** Exchange und Queue müssen mit den Namen im OCR-Worker übereinstimmen. */
    public static final String OCR_COMPLETED_EXCHANGE = "document.ocr.completed";
    public static final String GENAI_QUEUE = "document.genai";
    /** Nachrichten, die auch nach allen Wiederholungen nicht verarbeitet werden konnten. */
    public static final String GENAI_FAILED_QUEUE = "document.genai.failed";
    /** Muss mit dem Queue-Namen im REST-Server übereinstimmen. */
    public static final String SUMMARY_QUEUE = "document.summary";

    @Bean
    public FanoutExchange ocrCompletedExchange() {
        return new FanoutExchange(OCR_COMPLETED_EXCHANGE);
    }

    @Bean
    public Queue genAiQueue() {
        return new Queue(GENAI_QUEUE, true);
    }

    @Bean
    public Binding genAiBinding(Queue genAiQueue, FanoutExchange ocrCompletedExchange) {
        return BindingBuilder.bind(genAiQueue).to(ocrCompletedExchange);
    }

    @Bean
    public Queue genAiFailedQueue() {
        return new Queue(GENAI_FAILED_QUEUE, true);
    }

    @Bean
    public Queue summaryQueue() {
        return new Queue(SUMMARY_QUEUE, true);
    }

    /** JSON-Nachrichten in Java-Objekte umwandeln (Zieltyp = Parameter der @RabbitListener-Methode). */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
