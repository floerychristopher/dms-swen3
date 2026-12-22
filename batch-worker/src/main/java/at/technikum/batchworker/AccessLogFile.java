package at.technikum.batchworker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.configuration.annotation.JobScope;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Die Datei des laufenden Jobs. Alle Steps arbeiten mit demselben, einmal gelesenen Inhalt, auch wenn
 * jemand die Datei währenddessen ändert.
 */
@Component
@JobScope
public class AccessLogFile {
    private static final Logger log = LoggerFactory.getLogger(AccessLogFile.class);
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;

    private final Path file;
    private final Path archiveDir;
    private byte[] content;
    private String sha256;
    private String source;

    public AccessLogFile(@Value("#{jobParameters['file']}") String file, BatchProperties properties) {
        this.file = Path.of(file);
        this.archiveDir = properties.archiveDir();
    }

    /** Liest die Datei und prüft sie als Ganzes gegen access-log.xsd. */
    public void load() throws IOException, SAXException, ParserConfigurationException, NoSuchAlgorithmException {
        content = read(file);
        sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));

        var factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setSchema(SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                .newSchema(AccessLogFile.class.getResource("/access-log.xsd")));
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.newSAXParser().parse(new ByteArrayInputStream(content), new DefaultHandler() {
            @Override
            public void startElement(String uri, String localName, String qName, Attributes attributes) {
                if ("accessLog".equals(localName)) {
                    source = attributes.getValue("source").strip();
                }
            }

            @Override
            public void error(SAXParseException ex) throws SAXException {
                throw ex;
            }
        });
    }

    /** Verschiebt die importierte Datei ins Archiv. Eine inzwischen geänderte Datei bleibt für den nächsten Lauf liegen. */
    public void archive() throws IOException {
        if (!Arrays.equals(content, read(file))) {
            throw new IOException("Input changed while importing");
        }
        Path destination = archiveDir.resolve(sha256 + ".xml");
        try {
            Files.move(file, destination);
        } catch (FileAlreadyExistsException ex) {
            if (!Arrays.equals(content, read(destination))) {
                throw ex;
            }
            Files.delete(file);
        }
        log.info("Archived {}", name());
    }

    private static byte[] read(Path file) throws IOException {
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] content = stream.readNBytes(MAX_FILE_BYTES + 1);
            if (content.length > MAX_FILE_BYTES) {
                throw new IOException("XML file exceeds the 10 MiB size limit");
            }
            return content;
        }
    }

    public String name() {
        return file.getFileName().toString();
    }

    public byte[] content() {
        return content;
    }

    public String sha256() {
        return sha256;
    }

    public String source() {
        return source;
    }
}
