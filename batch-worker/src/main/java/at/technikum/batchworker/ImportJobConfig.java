package at.technikum.batchworker;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.xml.StaxEventItemReader;
import org.springframework.batch.infrastructure.item.xml.builder.StaxEventItemReaderBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.transaction.PlatformTransactionManager;

/** Der Job für eine Datei: prüfen, importieren, archivieren. */
@Configuration
public class ImportJobConfig {
    /**
     * Entspricht maxOccurs in access-log.xsd. Damit passt jede Datei in einen Chunk und wird in einer
     * Transaktion ganz oder gar nicht gespeichert.
     */
    static final int MAX_ENTRIES = 10_000;

    @Bean
    public Job accessLogImport(JobRepository repository, Step validateFile, Step importEntries, Step archiveFile) {
        return new JobBuilder("accessLogImport", repository)
                .start(validateFile)
                .next(importEntries)
                .next(archiveFile)
                .build();
    }

    @Bean
    public Step validateFile(JobRepository repository, PlatformTransactionManager transactions, AccessLogFile file) {
        return new StepBuilder("validateFile", repository)
                .tasklet((contribution, context) -> {
                    file.load();
                    return RepeatStatus.FINISHED;
                }, transactions)
                .build();
    }

    @Bean
    public Step importEntries(JobRepository repository, PlatformTransactionManager transactions,
                              StaxEventItemReader<AccessEntry> entryReader, AccessLogWriter writer) {
        return new StepBuilder("importEntries", repository)
                .<AccessEntry, AccessEntry>chunk(MAX_ENTRIES)
                .transactionManager(transactions)
                .reader(entryReader)
                .writer(writer)
                .build();
    }

    @Bean
    public Step archiveFile(JobRepository repository, PlatformTransactionManager transactions, AccessLogFile file) {
        return new StepBuilder("archiveFile", repository)
                .tasklet((contribution, context) -> {
                    file.archive();
                    return RepeatStatus.FINISHED;
                }, transactions)
                .build();
    }

    @Bean
    @StepScope
    public StaxEventItemReader<AccessEntry> entryReader(AccessLogFile file, Jaxb2Marshaller entryMarshaller) {
        return new StaxEventItemReaderBuilder<AccessEntry>()
                .saveState(false)
                .resource(new ByteArrayResource(file.content()))
                // Zeichensatz aus der XML-Deklaration übernehmen
                .encoding(null)
                .addFragmentRootElements("access")
                .unmarshaller(entryMarshaller)
                .build();
    }

    @Bean
    public Jaxb2Marshaller entryMarshaller() {
        var marshaller = new Jaxb2Marshaller();
        marshaller.setClassesToBeBound(AccessEntry.class);
        // Fehler wie ungültige Zeitstempel melden, statt das Feld leer zu lassen
        marshaller.setValidationEventHandler(event -> false);
        return marshaller;
    }
}
