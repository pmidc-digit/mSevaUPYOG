ALTER TABLE eg_report_email_log
    ADD COLUMN IF NOT EXISTS cache_key VARCHAR(64),
    ADD COLUMN IF NOT EXISTS file_store_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS file_store_url TEXT,
    ADD COLUMN IF NOT EXISTS expires_at BIGINT;

CREATE INDEX IF NOT EXISTS idx_eg_report_email_log_cache_lookup
    ON eg_report_email_log (cache_key, status, expires_at DESC);

CREATE INDEX IF NOT EXISTS idx_eg_report_email_log_expires_at
    ON eg_report_email_log (expires_at)
    WHERE file_store_id IS NOT NULL;
