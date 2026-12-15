package at.technikum.dms.messaging;

import at.technikum.dms.config.RabbitMQConfig;
import at.technikum.dms.service.DocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Empfängt die Ergebnisse der Worker und lässt sie in der Datenbank speichern. */
@Slf4j
@Component
@RequiredArgsConstructor
public class SummaryResultListener {
    private final DocumentService documentService;

    @RabbitListener(queues = RabbitMQConfig.SUMMARY_QUEUE)
    public void onSummaryResult(SummaryResultMessage message) {
        log.info("Received summary result for document {} (status: {})", message.documentId(), message.status());
        documentService.storeSummary(message.documentId(), message.status(), message.summary());
    }
}
