package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.indexing.DocumentIndex;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class IndexingListenerTest {

    @Test
    void indexesRecognizedText() {
        DocumentIndex index = mock(DocumentIndex.class);

        new IndexingListener(index).onOcrCompleted(new OcrCompletedMessage(1L, "Hello World"));

        verify(index).indexContent(1L, "Hello World");
    }
}
