package at.technikum.dms.messaging;

import at.technikum.dms.config.RabbitMQConfig;
import at.technikum.dms.repository.DocumentOutboxRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Eine Nachricht darf erst aus der Outbox verschwinden, wenn RabbitMQ sie sicher angenommen hat. */
@ExtendWith(MockitoExtension.class)
class DocumentMessagePublisherTest {
    private static final DocumentCreatedMessage MESSAGE = new DocumentCreatedMessage(1L, "Title", "a.pdf");

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private DocumentOutboxRepository outbox;

    @InjectMocks
    private DocumentMessagePublisher publisher;

    private void messageIsWaiting() {
        when(outbox.findFirstByOrderByDocumentId()).thenReturn(Optional.of(MESSAGE));
    }

    private void brokerAnswers(boolean ack, ReturnedMessage returned) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.setReturned(returned);
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(eq(""), eq(RabbitMQConfig.DOCUMENT_CREATED_QUEUE),
                any(Object.class), any(CorrelationData.class));
    }

    @Test
    void doesNothingWhenTheOutboxIsEmpty() {
        when(outbox.findFirstByOrderByDocumentId()).thenReturn(Optional.empty());

        publisher.publishNext();

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void deletesTheMessageOnceTheBrokerConfirmed() {
        messageIsWaiting();
        brokerAnswers(true, null);

        publisher.publishNext();

        verify(outbox).delete(MESSAGE);
    }

    @Test
    void keepsTheMessageWhenTheBrokerRejectsIt() {
        messageIsWaiting();
        brokerAnswers(false, null);

        publisher.publishNext();

        verify(outbox, never()).delete(any());
    }

    @Test
    void keepsTheMessageWhenItCannotBeRouted() {
        messageIsWaiting();
        brokerAnswers(true, new ReturnedMessage(new Message(new byte[0]), 312, "NO_ROUTE", "",
                RabbitMQConfig.DOCUMENT_CREATED_QUEUE));

        publisher.publishNext();

        verify(outbox, never()).delete(any());
    }

    @Test
    void keepsTheMessageWhenTheBrokerIsUnreachable() {
        messageIsWaiting();
        doThrow(new AmqpConnectException(new RuntimeException("down"))).when(rabbitTemplate)
                .convertAndSend(any(String.class), any(String.class), any(Object.class), any(CorrelationData.class));

        publisher.publishNext();

        verify(outbox, never()).delete(any());
    }

    @Test
    void keepsTheMessageAndTheInterruptFlagWhenInterrupted() {
        messageIsWaiting();
        Thread.currentThread().interrupt();
        try {
            publisher.publishNext();
        } finally {
            // Thread.interrupted() setzt das Flag zurück, damit es andere Tests nicht stört
            assertThat(Thread.interrupted()).isTrue();
        }
        verify(outbox, never()).delete(any());
    }
}
