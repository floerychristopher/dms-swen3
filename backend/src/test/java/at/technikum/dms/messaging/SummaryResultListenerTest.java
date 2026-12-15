package at.technikum.dms.messaging;

import at.technikum.dms.entity.SummaryStatus;
import at.technikum.dms.service.DocumentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SummaryResultListenerTest {

    @Mock
    private DocumentService documentService;

    @InjectMocks
    private SummaryResultListener listener;

    @Test
    void storesReceivedSummary() {
        listener.onSummaryResult(new SummaryResultMessage(1L, SummaryStatus.COMPLETED, "Short."));

        verify(documentService).storeSummary(1L, SummaryStatus.COMPLETED, "Short.");
    }
}
