package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.config.RabbitMQConfig;
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class SummaryFailureRecovererTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private SummaryResultPublisher publisher;

    private SummaryFailureRecoverer recoverer;

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).send(eq(""), eq(RabbitMQConfig.GENAI_FAILED_QUEUE), any(Message.class),
                any(CorrelationData.class));
        recoverer = new SummaryFailureRecoverer(rabbitTemplate, publisher, JsonMapper.builder().build());
    }

    private static Message message(String json) {
        return new Message(json.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }

    @Test
    void keepsMessageAndReportsFailure() {
        recoverer.recover(message("{\"documentId\": 7, \"text\": \"Hello World\"}"),
                new IllegalStateException("HTTP 503"));

        verify(publisher).publish(SummaryResultMessage.failed(7L));
    }

    @Test
    void keepsUnreadableMessageWithoutReporting() {
        recoverer.recover(message("not json"), new IllegalStateException("broken"));

        verifyNoInteractions(publisher);
    }
}
