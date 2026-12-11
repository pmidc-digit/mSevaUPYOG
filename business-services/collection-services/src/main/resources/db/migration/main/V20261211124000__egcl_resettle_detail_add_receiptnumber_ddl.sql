ALTER TABLE egcl_resettle_detail ADD COLUMN IF NOT EXISTS receiptnumber character varying(256);
CREATE INDEX IF NOT EXISTS idx_egcl_resettle_detail_receipt ON egcl_resettle_detail(receiptnumber);
