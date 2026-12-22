package at.technikum.batchworker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Importiert Zugriffsprotokolle: täglich zur eingestellten Uhrzeit oder mit --once sofort und einmalig. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class BatchApplication {

    public static void main(String[] args) {
        if (args.length > 1 || (args.length == 1 && !"--once".equals(args[0]))) {
            throw new IllegalArgumentException("Usage: BatchApplication [--once]");
        }
        var context = SpringApplication.run(BatchApplication.class, args);
        if (args.length == 1) {
            boolean success = context.getBean(FolderImporter.class).importAll();
            context.close();
            System.exit(success ? 0 : 1);
        }
    }
}
