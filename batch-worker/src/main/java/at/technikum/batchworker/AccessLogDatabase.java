package at.technikum.batchworker;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HexFormat;

final class AccessLogDatabase {
    private final String url;
    private final String user;
    private final String password;

    AccessLogDatabase(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    void initialize() throws SQLException {
        try (var connection = connect(); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            // Serialize schema initialization if the scheduled worker and a manual import start together.
            statement.execute("SELECT pg_advisory_xact_lock(10601804)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS access_log_imports (
                        file_sha256 CHAR(64) PRIMARY KEY,
                        filename TEXT NOT NULL,
                        source_system TEXT NOT NULL,
                        entry_count INTEGER NOT NULL,
                        imported_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS external_access_logs (
                        file_sha256 CHAR(64) NOT NULL REFERENCES access_log_imports(file_sha256),
                        entry_number INTEGER NOT NULL,
                        occurred_at TIMESTAMPTZ NOT NULL,
                        principal TEXT NOT NULL,
                        resource TEXT NOT NULL,
                        action TEXT NOT NULL,
                        outcome TEXT NOT NULL CHECK (outcome IN ('ALLOWED', 'DENIED')),
                        PRIMARY KEY (file_sha256, entry_number)
                    )
                    """);
            connection.commit();
        }
    }

    boolean store(String digest, String filename, AccessLogXml.AccessLog report) throws SQLException {
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            try {
                boolean inserted = insertImport(connection, digest, filename, report);
                if (inserted) {
                    insertEntries(connection, digest, report);
                }
                connection.commit();
                return inserted;
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    private boolean insertImport(Connection connection, String digest, String filename,
                                 AccessLogXml.AccessLog report) throws SQLException {
        try (var insert = connection.prepareStatement("""
                INSERT INTO access_log_imports (file_sha256, filename, source_system, entry_count)
                VALUES (?, ?, ?, ?) ON CONFLICT (file_sha256) DO NOTHING
                """)) {
            insert.setString(1, digest);
            insert.setString(2, filename);
            insert.setString(3, report.source());
            insert.setInt(4, report.entries().size());
            return insert.executeUpdate() == 1;
        }
    }

    private void insertEntries(Connection connection, String digest, AccessLogXml.AccessLog report)
            throws SQLException {
        try (var insert = connection.prepareStatement("""
                INSERT INTO external_access_logs
                    (file_sha256, entry_number, occurred_at, principal, resource, action, outcome)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            int position = 0;
            for (var entry : report.entries()) {
                insert.setString(1, digest);
                insert.setInt(2, ++position);
                insert.setObject(3, entry.occurredAt());
                insert.setString(4, entry.principal());
                insert.setString(5, entry.resource());
                insert.setString(6, entry.action());
                insert.setString(7, entry.outcome());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private Connection connect() throws SQLException {
        var properties = new java.util.Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "5");
        properties.setProperty("socketTimeout", "60");
        return DriverManager.getConnection(url, properties);
    }

    static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Missing SHA-256 support", ex);
        }
    }
}
