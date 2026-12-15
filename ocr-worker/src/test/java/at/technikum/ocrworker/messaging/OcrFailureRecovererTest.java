package at.technikum.ocrworker.messaging;

import at.technikum.ocrworker.config.RabbitMQConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OcrFailureRecovererTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Test
    void keepsMessageAndReportsMissingSummary() {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).send(eq(""), eq(RabbitMQConfig.OCR_FAILED_QUEUE), any(Message.class),
                any(CorrelationData.class));
        var message = new Message("{\"documentId\": 7, \"title\": \"Invoice\", \"storageKey\": \"a.pdf\"}"
                .getBytes(StandardCharsets.UTF_8), new MessageProperties());

        new OcrFailureRecoverer(rabbitTemplate, JsonMapper.builder().build())
                .recover(message, new IllegalStateException("broken PDF"));

        verify(rabbitTemplate).convertAndSend("", RabbitMQConfig.SUMMARY_QUEUE,
                (Object) new OcrFailureRecoverer.SummaryFailed(7L, "FAILED"));
    }
}
