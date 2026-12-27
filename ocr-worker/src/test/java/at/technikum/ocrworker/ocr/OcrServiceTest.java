package at.technikum.ocrworker.ocr;

import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.ErrorResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Testet den Ablauf der Texterkennung. MinIO ist ein Mock, Poppler und Tesseract werden simuliert. */
@ExtendWith(MockitoExtension.class)
class OcrServiceTest {
    private static final String KEY = "a.pdf";
    private static final String RESULT_KEY = "ocr/a.pdf.txt";

    @Mock
    private MinioClient storage;

    private FakeToolsOcrService service;

    /** Schreibt die Ausgabedateien, die sonst pdfinfo, pdftoppm und tesseract erzeugen. */
    private static class FakeToolsOcrService extends OcrService {
        private final List<List<String>> commands = new ArrayList<>();
        private String pdfInfo = "Title: Test\nPages:          2\n";
        private boolean interrupted;
        private Path workspace;
        private int page;

        FakeToolsOcrService(MinioClient storage) {
            super(storage, "deu+eng");
        }

        @Override
        void run(Path workspace, Path stdout, long deadline, String... command)
                throws IOException, InterruptedException {
            this.workspace = workspace;
            commands.add(List.of(command));
            if (interrupted) {
                throw new InterruptedException();
            }
            switch (command[0]) {
                case "pdfinfo" -> Files.writeString(stdout, pdfInfo);
                case "pdftoppm" -> Files.createFile(Path.of(command[command.length - 1] + ".png"));
                case "tesseract" -> Files.writeString(stdout, "Größe " + ++page);
                default -> throw new IOException("Unexpected command " + command[0]);
            }
        }
    }

    @BeforeEach
    void setUp() {
        service = new FakeToolsOcrService(storage);
    }

    private void pdfIsStored() throws Exception {
        when(storage.getObject(any(GetObjectArgs.class))).thenReturn(new GetObjectResponse(null, "documents", null, KEY,
                new ByteArrayInputStream("%PDF-1.4".getBytes(StandardCharsets.UTF_8))));
    }

    private static ErrorResponseException minioError(String code) {
        ErrorResponse response = mock(ErrorResponse.class);
        when(response.code()).thenReturn(code);
        ErrorResponseException error = mock(ErrorResponseException.class);
        when(error.errorResponse()).thenReturn(response);
        return error;
    }

    @Test
    void recognizesAllPagesAndStoresTheText() throws Exception {
        pdfIsStored();
        byte[][] uploaded = new byte[1][];
        when(storage.putObject(any(PutObjectArgs.class))).thenAnswer(invocation -> {
            PutObjectArgs args = invocation.getArgument(0);
            assertThat(args.object()).isEqualTo(RESULT_KEY);
            uploaded[0] = args.stream().readAllBytes();
            return null;
        });

        // Seiten sind durch einen Seitenumbruch getrennt
        assertThat(service.process(1L, KEY)).contains("Größe 1\f\nGröße 2");

        assertThat(uploaded[0]).asString(StandardCharsets.UTF_8).isEqualTo("Größe 1\f\nGröße 2");
        assertThat(service.commands).extracting(List::getFirst)
                .containsExactly("pdfinfo", "pdftoppm", "tesseract", "pdftoppm", "tesseract");
        assertThat(service.commands.get(2)).containsSequence("-l", "deu+eng");
        assertThat(service.workspace).doesNotExist();
    }

    @Test
    void skipsDocumentsWhosePdfIsMissing() throws Exception {
        ErrorResponseException error = minioError("NoSuchKey");
        when(storage.getObject(any(GetObjectArgs.class))).thenThrow(error);

        assertThat(service.process(1L, KEY)).isEmpty();
        assertThat(service.commands).isEmpty();
    }

    @Test
    void failsWhenTheDownloadIsRejected() throws Exception {
        ErrorResponseException error = minioError("AccessDenied");
        when(storage.getObject(any(GetObjectArgs.class))).thenThrow(error);

        assertThatThrownBy(() -> service.process(1L, KEY)).isInstanceOf(OcrProcessingException.class).hasCause(error);
    }

    @Test
    void removesTheTextWhenTheDocumentWasDeletedMeanwhile() throws Exception {
        pdfIsStored();
        ErrorResponseException error = minioError("NoSuchKey");
        when(storage.statObject(any(StatObjectArgs.class))).thenThrow(error);

        assertThat(service.process(1L, KEY)).isEmpty();

        ArgumentCaptor<RemoveObjectArgs> removed = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(storage).removeObject(removed.capture());
        assertThat(removed.getValue().object()).isEqualTo(RESULT_KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no page count", "Pages: 0", "Pages: 101"})
    void rejectsUnsupportedPageCounts(String pdfInfo) throws Exception {
        pdfIsStored();
        service.pdfInfo = pdfInfo;

        assertThatThrownBy(() -> service.process(1L, KEY)).isInstanceOf(OcrProcessingException.class)
                .hasMessageContaining("document 1");
        verify(storage, never()).putObject(any());
        assertThat(service.workspace).doesNotExist();
    }

    @Test
    void keepsTheInterruptFlag() throws Exception {
        pdfIsStored();
        service.interrupted = true;
        try {
            assertThatThrownBy(() -> service.process(1L, KEY)).isInstanceOf(OcrProcessingException.class)
                    .hasMessageContaining("interrupted");
        } finally {
            // Thread.interrupted() setzt das Flag zurück, damit es andere Tests nicht stört
            assertThat(Thread.interrupted()).isTrue();
        }
    }

    // Die folgenden Tests starten echte Prozesse; java ist überall vorhanden, wo die Tests laufen

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    private static long deadlineIn(Duration duration) {
        return System.nanoTime() + duration.toNanos();
    }

    @Test
    void run_writesTheOutputToTheFile(@TempDir Path folder) throws Exception {
        Path output = folder.resolve("out.txt");

        new OcrService(storage, "eng").run(folder, output, deadlineIn(Duration.ofSeconds(40)), JAVA, "--version");

        assertThat(output).content().isNotBlank();
    }

    @Test
    void run_reportsExitCodeAndErrorOutput(@TempDir Path folder) {
        assertThatThrownBy(() -> new OcrService(storage, "eng")
                .run(folder, null, deadlineIn(Duration.ofSeconds(40)), JAVA, "--unknown-option"))
                .isInstanceOf(IOException.class).hasMessageContaining("exited with 1")
                .hasMessageContaining("unknown-option");
    }

    @Test
    void run_stopsProgramsThatTakeTooLong(@TempDir Path folder) {
        assertThatThrownBy(() -> new OcrService(storage, "eng")
                .run(folder, null, deadlineIn(Duration.ofMillis(1)), JAVA, "--version"))
                .isInstanceOf(IOException.class).hasMessageContaining("time");
    }
}
