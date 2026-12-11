ALTER TABLE egbs_payment_backupdate_audit ADD COLUMN IF NOT EXISTS createdtime BIGINT;
ALTER TABLE egbs_payment_backupdate_audit ADD COLUMN IF NOT EXISTS lastmodifiedtime BIGINT;
