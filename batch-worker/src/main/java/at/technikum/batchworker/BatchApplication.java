package at.technikum.batchworker;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

public final class BatchApplication {
    private static final System.Logger LOG = System.getLogger(BatchApplication.class.getName());
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    private final Path input;
    private final Path archive;
    private final AccessLogXml xml = new AccessLogXml();
    private final AccessLogDatabase database;

    private BatchApplication(Path input, Path archive, AccessLogDatabase database) {
        this.input = input;
        this.archive = archive;
        this.database = database;
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 1 || (args.length == 1 && !"--once".equals(args[0]))) {
            throw new IllegalArgumentException("Usage: BatchApplication [--once]");
        }
        var input = Path.of(required("BATCH_INPUT_DIR"));
        var archive = Path.of(required("BATCH_ARCHIVE_DIR"));
        Files.createDirectories(input);
        Files.createDirectories(archive);
        if (Files.isSameFile(input, archive)) {
            throw new IllegalArgumentException("Input and archive must be different folders");
        }
        String pattern = env("BATCH_FILENAME_GLOB", "*.xml");
        FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        LocalTime time = LocalTime.parse(env("BATCH_RUN_TIME", "01:00"));
        ZoneId zone = ZoneId.of(env("BATCH_TIME_ZONE", "Europe/Vienna"));
        var database = new AccessLogDatabase(required("BATCH_DB_URL"),
                required("BATCH_DB_USER"), required("BATCH_DB_PASSWORD"));
        database.initialize();
        var worker = new BatchApplication(input, archive, database);

        if (args.length == 1) {
            if (!worker.processFolder(pattern)) {
                System.exit(1);
            }
            return;
        }

        while (!Thread.currentThread().isInterrupted()) {
            var nextRun = nextRun(ZonedDateTime.now(zone), time);
            LOG.log(System.Logger.Level.INFO, "Next batch run: {0}", nextRun);
            while (ZonedDateTime.now(zone).isBefore(nextRun)) {
                long seconds = Duration.between(ZonedDateTime.now(zone), nextRun).toSeconds();
                TimeUnit.SECONDS.sleep(Math.clamp(seconds + 1, 1, 60));
            }
            worker.processFolder(pattern);
        }
    }

    static ZonedDateTime nextRun(ZonedDateTime now, LocalTime time) {
        var today = now.toLocalDate().atTime(time).atZone(now.getZone());
        return today.isAfter(now) ? today : now.toLocalDate().plusDays(1).atTime(time).atZone(now.getZone());
    }

    private boolean processFolder(String pattern) {
        boolean success = true;
        LOG.log(System.Logger.Level.INFO, "Scanning {0} for {1}", input, pattern);
        try (var files = Files.newDirectoryStream(input, pattern)) {
            for (Path file : files) {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try {
                    processFile(file);
                } catch (Exception ex) {
                    success = false;
                    LOG.log(System.Logger.Level.ERROR, "Could not import " + file.getFileName(), ex);
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException ex) {
            LOG.log(System.Logger.Level.ERROR, "Could not scan " + input, ex);
            return false;
        }
        return success;
    }

    private void processFile(Path file) throws IOException, SQLException, AccessLogXml.InvalidXmlException {
        byte[] content = readFile(file);
        String digest = AccessLogDatabase.digest(content);
        var destination = archive.resolve(digest + ".xml");
        var parsed = xml.parse(content);
        boolean inserted = database.store(digest, file.getFileName().toString(), parsed);

        // Producers drop complete files into the input directory by renaming them.
        // If a file changed while we worked, leave the newer version for the next run.
        if (!Arrays.equals(content, readFile(file))) {
            throw new IOException("Input changed while importing");
        }
        try {
            Files.move(file, destination);
        } catch (java.nio.file.FileAlreadyExistsException ex) {
            if (!Arrays.equals(content, readFile(destination))) {
                throw ex;
            }
            Files.delete(file);
        }
        LOG.log(System.Logger.Level.INFO, "{0} {1} entries from {2} and archived the file",
                inserted ? "Imported" : "Already imported", parsed.entries().size(), file.getFileName());
    }

    private static byte[] readFile(Path file) throws IOException {
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] content = stream.readNBytes(MAX_FILE_BYTES + 1);
            if (content.length > MAX_FILE_BYTES) {
                throw new IOException("XML file exceeds the 10 MiB size limit");
            }
            return content;
        }
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing environment variable " + key);
        }
        return value;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
