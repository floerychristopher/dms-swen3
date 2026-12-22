package at.technikum.batchworker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.database.JdbcBatchItemWriter;
import org.springframework.batch.infrastructure.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/** Speichert Datei und Einträge in der Transaktion des Chunks; bereits importierte Inhalte überspringt er. */
@Component
public class AccessLogWriter implements ItemWriter<AccessEntry> {
    private static final Logger log = LoggerFactory.getLogger(AccessLogWriter.class);

    private final JdbcTemplate jdbc;
    private final AccessLogFile file;
    private final JdbcBatchItemWriter<AccessEntry> entries;

    public AccessLogWriter(DataSource dataSource, JdbcTemplate jdbc, AccessLogFile file) {
        this.jdbc = jdbc;
        this.file = file;
        this.entries = new JdbcBatchItemWriterBuilder<AccessEntry>()
                .dataSource(dataSource)
                .sql("""
                        INSERT INTO external_access_logs
                            (file_sha256, entry_number, occurred_at, principal, resource, action, outcome)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)
                .itemPreparedStatementSetter((entry, insert) -> {
                    insert.setString(1, file.sha256());
                    insert.setInt(2, entry.number);
                    insert.setObject(3, entry.timestamp);
                    insert.setString(4, entry.principal);
                    insert.setString(5, entry.resource);
                    insert.setString(6, entry.action);
                    insert.setString(7, entry.outcome);
                })
                .build();
        entries.afterPropertiesSet();
    }

    @Override
    public void write(Chunk<? extends AccessEntry> chunk) throws Exception {
        boolean inserted = jdbc.update("""
                INSERT INTO access_log_imports (file_sha256, filename, source_system, entry_count)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, file.sha256(), file.name(), file.source(), chunk.size()) == 1;
        if (inserted) {
            entries.write(chunk);
        }
        log.info("{} {} entries from {}", inserted ? "Imported" : "Already imported", chunk.size(), file.name());
    }
}
