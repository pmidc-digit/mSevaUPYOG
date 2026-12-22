CREATE TABLE IF NOT EXISTS eg_report_email_log (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL,
    module_name VARCHAR(128) NOT NULL,
    report_name VARCHAR(256) NOT NULL,
    recipient_email VARCHAR(256) NOT NULL,
    user_uuid VARCHAR(64),
    user_name VARCHAR(256),
    user_type VARCHAR(64),
    from_date VARCHAR(64),
    to_date VARCHAR(64),
    row_count INTEGER,
    file_name VARCHAR(256),
    attachment_size_bytes BIGINT,
    compressed BOOLEAN DEFAULT FALSE,
    status VARCHAR(32) NOT NULL,
    error_message TEXT,
    search_params_json TEXT,
    created_time BIGINT NOT NULL,
    completed_time BIGINT
);

CREATE INDEX IF NOT EXISTS idx_eg_report_email_log_tenant_report
    ON eg_report_email_log (tenant_id, report_name, created_time DESC);

CREATE INDEX IF NOT EXISTS idx_eg_report_email_log_recipient
    ON eg_report_email_log (recipient_email, created_time DESC);
