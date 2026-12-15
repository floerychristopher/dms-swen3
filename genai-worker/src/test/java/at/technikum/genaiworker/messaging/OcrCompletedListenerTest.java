package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.genai.GenAiRequestException;
import at.technikum.genaiworker.genai.GenAiUnavailableException;
import at.technikum.genaiworker.service.SummaryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OcrCompletedListenerTest {
    private static final OcrCompletedMessage MESSAGE = new OcrCompletedMessage(1L, "Hello World");

    @Mock
    private SummaryService summaryService;

    @Mock
    private SummaryResultPublisher publisher;

    @InjectMocks
    private OcrCompletedListener listener;

    @Test
    void publishesSummary() {
        when(summaryService.summarize(1L, "Hello World")).thenReturn("Short.");

        listener.onOcrCompleted(MESSAGE);

        verify(publisher).publish(SummaryResultMessage.completed(1L, "Short."));
    }

    @Test
    void reportsPermanentFailureImmediately() {
        when(summaryService.summarize(1L, "Hello World")).thenThrow(new GenAiRequestException("invalid key"));

        listener.onOcrCompleted(MESSAGE);

        verify(publisher).publish(SummaryResultMessage.failed(1L));
    }

    @Test
    void letsTemporaryFailureThroughForRetry() {
        when(summaryService.summarize(1L, "Hello World")).thenThrow(new GenAiUnavailableException("HTTP 503", null));

        assertThatThrownBy(() -> listener.onOcrCompleted(MESSAGE)).isInstanceOf(GenAiUnavailableException.class);
        verifyNoInteractions(publisher);
    }
}
