-- file_sha256 verhindert, dass derselbe Inhalt zweimal importiert wird
CREATE TABLE IF NOT EXISTS access_log_imports (
    file_sha256 CHAR(64) PRIMARY KEY,
    filename TEXT NOT NULL,
    source_system TEXT NOT NULL,
    entry_count INTEGER NOT NULL,
    imported_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS external_access_logs (
    file_sha256 CHAR(64) NOT NULL REFERENCES access_log_imports(file_sha256),
    entry_number INTEGER NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    principal TEXT NOT NULL,
    resource TEXT NOT NULL,
    action TEXT NOT NULL,
    outcome TEXT NOT NULL CHECK (outcome IN ('ALLOWED', 'DENIED')),
    PRIMARY KEY (file_sha256, entry_number)
);
