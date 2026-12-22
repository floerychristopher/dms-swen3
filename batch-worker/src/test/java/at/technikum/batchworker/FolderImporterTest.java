package at.technikum.batchworker;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Testet den ganzen Job mit echten Dateien und einer In-Memory-Datenbank. */
@SpringBootTest(args = "--once", properties = {
        "BATCH_DB_URL=jdbc:h2:mem:batch;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "BATCH_DB_USER=sa", "BATCH_DB_PASSWORD=", "spring.datasource.hikari.data-source-properties="})
class FolderImporterTest {
    private static final String VALID = entry("2026-01-02T03:04:05Z", "ALLOWED");

    @TempDir
    static Path folder;

    @Autowired
    private FolderImporter importer;
    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) {
        registry.add("BATCH_INPUT_DIR", () -> folder.resolve("input").toString());
        registry.add("BATCH_ARCHIVE_DIR", () -> folder.resolve("archive").toString());
    }

    @BeforeEach
    void cleanUp() throws IOException {
        jdbc.update("DELETE FROM external_access_logs");
        jdbc.update("DELETE FROM access_log_imports");
        for (String name : List.of("input", "archive")) {
            for (Path file : files(name)) {
                Files.delete(file);
            }
        }
    }

    @Test
    void importsEntriesInOrderAndArchivesTheFile() throws IOException {
        write("log.xml", document(entry(" 2026-01-02T03:04:05+05:30 ", " DENIED ") + VALID));

        assertThat(importer.importAll()).isTrue();

        assertThat(jdbc.queryForMap("SELECT filename, source_system, entry_count FROM access_log_imports"))
                .containsEntry("filename", "log.xml").containsEntry("source_system", "demo portal")
                .containsEntry("entry_count", 2);
        assertThat(jdbc.queryForList("SELECT outcome FROM external_access_logs ORDER BY entry_number", String.class))
                .containsExactly("DENIED", "ALLOWED");
        assertThat(jdbc.queryForObject("SELECT occurred_at FROM external_access_logs WHERE entry_number = 1",
                OffsetDateTime.class)).isAtSameInstantAs(OffsetDateTime.parse("2026-01-01T21:34:05Z"));
        assertThat(jdbc.queryForList("SELECT DISTINCT principal FROM external_access_logs", String.class))
                .containsExactly("Jürgen & Co");
        assertThat(files("input")).isEmpty();
        String digest = jdbc.queryForObject("SELECT file_sha256 FROM access_log_imports", String.class);
        assertThat(files("archive")).containsExactly(folder.resolve("archive").resolve(digest + ".xml"));
    }

    @Test
    void importsTheSameContentOnlyOnce() throws IOException {
        write("first.xml", document(VALID));
        write("second.xml", document(VALID));
        assertThat(importer.importAll()).isTrue();
        write("third.xml", document(VALID));
        assertThat(importer.importAll()).isTrue();

        assertThat(count("access_log_imports")).isEqualTo(1);
        assertThat(count("external_access_logs")).isEqualTo(1);
        assertThat(files("input")).isEmpty();
        assertThat(files("archive")).hasSize(1);
    }

    @Test
    void readsTheEncodingFromTheXmlDeclaration() throws IOException {
        String xml = document(VALID).replace("UTF-8", "ISO-8859-1");
        Files.write(folder.resolve("input/latin.xml"), xml.getBytes(Charset.forName("ISO-8859-1")));

        assertThat(importer.importAll()).isTrue();
        assertThat(jdbc.queryForObject("SELECT principal FROM external_access_logs", String.class))
                .isEqualTo("Jürgen & Co");
    }

    @Test
    void importsTheMaximumNumberOfEntries() throws IOException {
        write("big.xml", document(VALID.repeat(ImportJobConfig.MAX_ENTRIES)));

        assertThat(importer.importAll()).isTrue();
        assertThat(count("external_access_logs")).isEqualTo(ImportJobConfig.MAX_ENTRIES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<accessLog source='x'>",
            "<accessLog source='x'></accessLog>",
            "<!DOCTYPE accessLog><accessLog source='x'>VALID</accessLog>",
            "<accessLog source='x'>VALID<access timestamp='2026-01-02T03:04:05Z' principal='a' resource='b' action='c' outcome='MAYBE'/></accessLog>",
            // Laut XSD erlaubt, aber kein gültiger Zeitpunkt für Java
            "<accessLog source='x'>VALID<access timestamp='2026-01-02T24:00:00Z' principal='a' resource='b' action='c' outcome='DENIED'/></accessLog>"
    })
    void invalidFileStaysInTheInputFolderWithoutStoppingTheOthers(String xml) throws IOException {
        write("a-invalid.xml", xml.replace("VALID", VALID));
        write("b-valid.xml", document(VALID));

        assertThat(importer.importAll()).isFalse();

        assertThat(jdbc.queryForList("SELECT filename FROM access_log_imports", String.class))
                .containsExactly("b-valid.xml");
        assertThat(count("external_access_logs")).isEqualTo(1);
        assertThat(files("input")).containsExactly(folder.resolve("input/a-invalid.xml"));
    }

    @Test
    void rejectsFilesAboveTheSizeLimitAndIgnoresOtherNames() throws IOException {
        write("large.xml", document(VALID + " ".repeat(10 * 1024 * 1024)));
        assertThat(importer.importAll()).isFalse();
        Files.delete(folder.resolve("input/large.xml"));

        write("notes.txt", "x");
        assertThat(importer.importAll()).isTrue();
        assertThat(files("input")).hasSize(1);
        assertThat(count("access_log_imports")).isZero();
    }

    private static String entry(String timestamp, String outcome) {
        return "<access timestamp=\"%s\" principal=\"Jürgen  &amp; Co\" resource=\"/documents/1\" action=\"READ\" outcome=\"%s\"/>"
                .formatted(timestamp, outcome);
    }

    private static String document(String entries) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<accessLog source=\" demo  portal \">" + entries + "</accessLog>";
    }

    private static void write(String name, String content) throws IOException {
        Files.writeString(folder.resolve("input").resolve(name), content, StandardCharsets.UTF_8);
    }

    private static List<Path> files(String name) throws IOException {
        try (var files = Files.list(folder.resolve(name))) {
            return files.toList();
        }
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
