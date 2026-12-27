package at.technikum.dms.storage;

import at.technikum.dms.exception.InvalidPdfException;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.ErrorResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit-Tests für den Service-Agent zu MinIO. Der MinioClient ist ein Mock. */
@ExtendWith(MockitoExtension.class)
class DocumentStorageTest {

    @Mock
    private MinioClient client;

    private DocumentStorage storage;

    @BeforeEach
    void startTransaction() {
        storage = new DocumentStorage(client);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void endTransaction() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "test.pdf", "application/pdf", content.getBytes(StandardCharsets.UTF_8));
    }

    private void bucketExists(boolean exists) throws Exception {
        when(client.bucketExists(any(BucketExistsArgs.class))).thenReturn(exists);
    }

    private static ErrorResponseException minioError(String code) {
        ErrorResponse response = mock(ErrorResponse.class);
        when(response.code()).thenReturn(code);
        ErrorResponseException error = mock(ErrorResponseException.class);
        when(error.errorResponse()).thenReturn(response);
        return error;
    }

    @Test
    void store_uploadsTheCompletePdf() throws Exception {
        bucketExists(true);
        byte[][] uploaded = new byte[1][];
        when(client.putObject(any(PutObjectArgs.class))).thenAnswer(invocation -> {
            uploaded[0] = invocation.<PutObjectArgs>getArgument(0).stream().readAllBytes();
            return null;
        });

        String key = storage.store(file("%PDF-1.4 content"));

        assertThat(key).endsWith(".pdf");
        // Die Prüfung des Headers darf keine Bytes verschlucken
        assertThat(uploaded[0]).asString(StandardCharsets.UTF_8).isEqualTo("%PDF-1.4 content");
        ArgumentCaptor<PutObjectArgs> args = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(args.capture());
        assertThat(args.getValue().object()).isEqualTo(key);
        assertThat(args.getValue().bucket()).isEqualTo("documents");
        verify(client, never()).makeBucket(any());
    }

    @Test
    void store_rejectsFilesWithoutPdfHeader() {
        assertThatThrownBy(() -> storage.store(file("plain text"))).isInstanceOf(InvalidPdfException.class);
        verifyNoInteractions(client);
    }

    @Test
    void store_createsMissingBucket() throws Exception {
        bucketExists(false);

        storage.store(file("%PDF-1.4"));

        verify(client).makeBucket(any(MakeBucketArgs.class));
        verify(client).putObject(any(PutObjectArgs.class));
    }

    @Test
    void store_ignoresThatAnotherRequestCreatedTheBucket() throws Exception {
        bucketExists(false);
        ErrorResponseException error = minioError("BucketAlreadyOwnedByYou");
        doThrow(error).when(client).makeBucket(any(MakeBucketArgs.class));

        storage.store(file("%PDF-1.4"));

        verify(client).putObject(any(PutObjectArgs.class));
    }

    @Test
    void store_reportsOtherBucketErrors() throws Exception {
        bucketExists(false);
        ErrorResponseException error = minioError("AccessDenied");
        doThrow(error).when(client).makeBucket(any(MakeBucketArgs.class));

        assertThatThrownBy(() -> storage.store(file("%PDF-1.4")))
                .isInstanceOf(DocumentStorageException.class).hasCause(error);
        verify(client, never()).putObject(any());
    }

    @Test
    void store_wrapsConnectionErrors() throws Exception {
        when(client.bucketExists(any(BucketExistsArgs.class))).thenThrow(new IOException("down"));

        assertThatThrownBy(() -> storage.store(file("%PDF-1.4"))).isInstanceOf(DocumentStorageException.class);
    }

    @Test
    void store_removesThePdfOnlyWhenTheTransactionIsRolledBack() throws Exception {
        bucketExists(true);
        String key = storage.store(file("%PDF-1.4"));
        TransactionSynchronization synchronization = TransactionSynchronizationManager.getSynchronizations().getFirst();

        synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        verify(client, never()).removeObject(any());

        synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        ArgumentCaptor<RemoveObjectArgs> removed = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(client).removeObject(removed.capture());
        assertThat(removed.getValue().object()).isEqualTo(key);
    }

    @Test
    void removeAfterCommit_removesPdfAndOcrTextAfterTheCommit() throws Exception {
        storage.removeAfterCommit("a.pdf");
        verifyNoInteractions(client);

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);

        ArgumentCaptor<RemoveObjectArgs> removed = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(client, times(2)).removeObject(removed.capture());
        assertThat(removed.getAllValues()).extracting(RemoveObjectArgs::object)
                .containsExactly("a.pdf", "ocr/a.pdf.txt");
    }

    @Test
    void removeAfterCommit_doesNotFailWhenMinioIsDown() throws Exception {
        doThrow(new IOException("down")).when(client).removeObject(any(RemoveObjectArgs.class));
        storage.removeAfterCommit("a.pdf");

        assertThatCode(() -> TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit)).doesNotThrowAnyException();
    }
}
