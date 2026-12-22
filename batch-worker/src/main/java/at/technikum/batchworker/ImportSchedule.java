package at.technikum.batchworker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.concurrent.TimeUnit;

/**
 * Startet den täglichen Import. Vergleicht regelmäßig die Uhrzeit, statt per Cron bis zum Termin zu warten:
 * war der Rechner im Standby, würde ein Cron-Timer um diese Zeit zu spät auslösen.
 */
@Component
public class ImportSchedule {
    private static final Logger log = LoggerFactory.getLogger(ImportSchedule.class);

    private final FolderImporter importer;
    private final BatchProperties properties;
    private final boolean enabled;
    private ZonedDateTime nextRun;

    public ImportSchedule(FolderImporter importer, BatchProperties properties, ApplicationArguments arguments) {
        this.importer = importer;
        this.properties = properties;
        this.enabled = !arguments.containsOption("once");
        if (enabled) {
            planNextRun();
        }
    }

    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.SECONDS)
    void importIfDue() {
        if (enabled && !ZonedDateTime.now(properties.timeZone()).isBefore(nextRun)) {
            importer.importAll();
            planNextRun();
        }
    }

    private void planNextRun() {
        nextRun = nextRun(ZonedDateTime.now(properties.timeZone()), properties.runTime());
        log.info("Next batch run: {}", nextRun);
    }

    static ZonedDateTime nextRun(ZonedDateTime now, LocalTime time) {
        var today = now.toLocalDate().atTime(time).atZone(now.getZone());
        return today.isAfter(now) ? today : now.toLocalDate().plusDays(1).atTime(time).atZone(now.getZone());
    }
}
