package at.technikum.ocrworker.messaging;

import at.technikum.ocrworker.ocr.OcrService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OcrListenerTest {

    @Mock
    private OcrService ocrService;

    @Mock
    private OcrCompletedPublisher publisher;

    @InjectMocks
    private OcrListener listener;

    @Test
    void publishesTextAfterOcr() {
        when(ocrService.process(1L, "a.pdf")).thenReturn(Optional.of("Hello World"));

        listener.onDocumentCreated(new DocumentCreatedMessage(1L, "Invoice", "a.pdf"));

        verify(publisher).publish(new OcrCompletedMessage(1L, "Hello World"));
    }

    @Test
    void publishesNothingWhenDocumentWasDeleted() {
        when(ocrService.process(1L, "a.pdf")).thenReturn(Optional.empty());

        listener.onDocumentCreated(new DocumentCreatedMessage(1L, "Invoice", "a.pdf"));

        verifyNoInteractions(publisher);
    }

    @Test
    void skipsDocumentsWithoutPdf() {
        listener.onDocumentCreated(new DocumentCreatedMessage(1L, "Invoice", null));

        verifyNoInteractions(ocrService, publisher);
    }
}
