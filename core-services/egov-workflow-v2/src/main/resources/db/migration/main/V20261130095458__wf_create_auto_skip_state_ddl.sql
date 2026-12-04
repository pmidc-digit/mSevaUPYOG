-- Migration: Create eg_wf_auto_skip_state table
-- Table stores workflow auto-skip state configuration

CREATE TABLE IF NOT EXISTS eg_wf_auto_skip_state (

    id                  character varying(64)   NOT NULL,
    business_service    character varying(64)   NOT NULL,
    tenantid            character varying(64)   NOT NULL,
    state               character varying(256),
    isactive            boolean,
    created_by          character varying(64)   NOT NULL,
    created_date        bigint,
    last_modified_by    character varying(64)   NOT NULL,
    last_modified_date  bigint,
    comment             character varying(1024),
    module 				character varying(64) 	NOT NULL,

    CONSTRAINT pk_eg_wf_auto_skip_state PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_eg_wf_auto_skip_state_business_service
    ON eg_wf_auto_skip_state (business_service);

CREATE INDEX IF NOT EXISTS idx_eg_wf_auto_skip_state_tenantid
    ON eg_wf_auto_skip_state (tenantid);

 -- Table stores workflow auto-skip state configuration Audit Details

CREATE TABLE IF NOT EXISTS eg_wf_auto_skip_state_audit (

    id                  character varying(64)   NOT NULL,
    business_service    character varying(64)   NOT NULL,
    tenantid            character varying(64)   NOT NULL,
    state               character varying(256),
    isactive            boolean,
    created_by          character varying(64)   NOT NULL,
    created_date        bigint,
    last_modified_by    character varying(64)   NOT NULL,
    last_modified_date  bigint,
    comment             character varying(1024),
    module 				character varying(64) 	NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_eg_wf_auto_skip_state_audit_business_service
    ON eg_wf_auto_skip_state_audit (business_service);

CREATE INDEX IF NOT EXISTS idx_eg_wf_auto_skip_state_audit_tenantid
    ON eg_wf_auto_skip_state_audit (tenantid);
    