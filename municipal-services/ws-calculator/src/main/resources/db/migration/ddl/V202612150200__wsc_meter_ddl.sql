CREATE TABLE IF NOT EXISTS public.eg_ws_meterreading_audit
(
    id character varying(64) COLLATE pg_catalog."default",
    connectionno character varying(64) COLLATE pg_catalog."default",
    billingperiod character varying(64) COLLATE pg_catalog."default" NOT NULL,
    meterstatus character varying(64) COLLATE pg_catalog."default" NOT NULL,
    lastreading numeric NOT NULL,
    lastreadingdate bigint NOT NULL,
    currentreading numeric NOT NULL,
    currentreadingdate bigint NOT NULL,
    consumption numeric,
    createdby character varying(64) COLLATE pg_catalog."default",
    lastmodifiedby character varying(64) COLLATE pg_catalog."default",
    createdtime bigint,
    lastmodifiedtime bigint,
    tenantid character varying(64) COLLATE pg_catalog."default",
    CONSTRAINT uk_eg_ws_meterreading_audit UNIQUE (id)
    );

CREATE INDEX IF NOT EXISTS index_eg_ws_meterreading_audit_tenantid ON eg_ws_meterreading_audit (tenantid);
CREATE INDEX IF NOT EXISTS index_eg_ws_meterreading_audit_connectionno ON eg_ws_meterreading_audit (connectionno);
