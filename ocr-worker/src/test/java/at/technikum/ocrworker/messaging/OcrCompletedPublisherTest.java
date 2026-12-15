package at.technikum.ocrworker.messaging;

import at.technikum.ocrworker.config.RabbitMQConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class OcrCompletedPublisherTest {
    private static final OcrCompletedMessage MESSAGE = new OcrCompletedMessage(1L, "Hello World");

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private OcrCompletedPublisher publisher;

    private void brokerAnswers(boolean ack) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.OCR_COMPLETED_EXCHANGE), eq(""),
                eq((Object) MESSAGE), any(CorrelationData.class));
    }

    @Test
    void succeedsWhenBrokerConfirms() {
        brokerAnswers(true);
        assertThatCode(() -> publisher.publish(MESSAGE)).doesNotThrowAnyException();
    }

    @Test
    void failsWhenBrokerRejects() {
        brokerAnswers(false);
        assertThatThrownBy(() -> publisher.publish(MESSAGE)).isInstanceOf(OcrMessagingException.class);
    }

    @Test
    void failsWhenBrokerIsUnreachable() {
        doThrow(new AmqpConnectException(new RuntimeException("down"))).when(rabbitTemplate)
                .convertAndSend(any(String.class), any(String.class), any(Object.class), any(CorrelationData.class));
        assertThatThrownBy(() -> publisher.publish(MESSAGE)).isInstanceOf(OcrMessagingException.class)
                .hasMessageContaining("document 1");
    }
}
