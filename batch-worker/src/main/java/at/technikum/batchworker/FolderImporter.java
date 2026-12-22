package at.technikum.batchworker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;

/** Startet für jede Datei im Eingangsordner einen eigenen Job. Eine fehlerhafte Datei hält die anderen nicht auf. */
@Component
public class FolderImporter {
    private static final Logger log = LoggerFactory.getLogger(FolderImporter.class);

    private final JobOperator jobOperator;
    private final Job accessLogImport;
    private final BatchProperties properties;

    public FolderImporter(JobOperator jobOperator, Job accessLogImport, BatchProperties properties) throws IOException {
        this.jobOperator = jobOperator;
        this.accessLogImport = accessLogImport;
        this.properties = properties;
        Files.createDirectories(properties.inputDir());
        Files.createDirectories(properties.archiveDir());
        if (Files.isSameFile(properties.inputDir(), properties.archiveDir())) {
            throw new IllegalArgumentException("Input and archive must be different folders");
        }
        // Ein ungültiges Muster soll beim Start auffallen, nicht erst in der Nacht
        FileSystems.getDefault().getPathMatcher("glob:" + properties.filenameGlob());
    }

    /** @return false, wenn mindestens eine Datei nicht importiert werden konnte */
    public boolean importAll() {
        boolean success = true;
        log.info("Scanning {} for {}", properties.inputDir(), properties.filenameGlob());
        try (var files = Files.newDirectoryStream(properties.inputDir(), properties.filenameGlob())) {
            for (Path file : files) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    success &= importFile(file);
                }
            }
        } catch (IOException | DirectoryIteratorException ex) {
            log.error("Could not scan {}", properties.inputDir(), ex);
            return false;
        }
        return success;
    }

    private boolean importFile(Path file) {
        try {
            // Jeder Versuch ist ein neuer Lauf: so blockiert auch ein hart abgebrochener Job die Datei nicht.
            // Doppelte Importe verhindert der Primärschlüssel von access_log_imports.
            var parameters = new JobParametersBuilder()
                    .addString("file", file.toString())
                    .addString("run", UUID.randomUUID().toString())
                    .toJobParameters();
            if (jobOperator.start(accessLogImport, parameters).getStatus() == BatchStatus.COMPLETED) {
                return true;
            }
            log.error("Could not import {}", file.getFileName());
        } catch (Exception ex) {
            log.error("Could not import {}", file.getFileName(), ex);
        }
        return false;
    }
}
