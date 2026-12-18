CREATE TABLE IF NOT EXISTS eg_obpas_auto_jump_config (
    id                  character varying(64)   NOT NULL,
    role_code           character varying(256)  NOT NULL,
    tenantid            character varying(64)   NOT NULL,
    category            character varying(256)  NOT NULL,
    subcategory         character varying(64)   NOT NULL,
    module              character varying(64)   NOT NULL,
    isactive            boolean                 DEFAULT true,
    created_by          character varying(64)   NOT NULL,
    created_date        bigint,
    last_modified_by    character varying(64)   NOT NULL,
    last_modified_date  bigint,

    CONSTRAINT pk_eg_obpas_auto_jump_config PRIMARY KEY (id),
    CONSTRAINT uk_eg_obpas_auto_jump_config UNIQUE (role_code, tenantid, category, subcategory, module)
);

CREATE INDEX IF NOT EXISTS idx_eg_obpas_auto_jump_config_tenantid_module
    ON eg_obpas_auto_jump_config (tenantid,module);

CREATE TABLE IF NOT EXISTS eg_obpas_auto_jump_config_audit (
    id                  character varying(64)   NOT NULL,
    role_code           character varying(256)  NOT NULL,
    tenantid            character varying(64)   NOT NULL,
    category            character varying(256)  NOT NULL,
    subcategory         character varying(64)   NOT NULL,
    module              character varying(64)   NOT NULL,
    isactive            boolean,
    created_by          character varying(64)   NOT NULL,
    created_date        bigint,
    last_modified_by    character varying(64)   NOT NULL,
    last_modified_date  bigint
);

CREATE INDEX IF NOT EXISTS idx_eg_obpas_auto_jump_config_audit_id
    ON eg_obpas_auto_jump_config_audit (id);