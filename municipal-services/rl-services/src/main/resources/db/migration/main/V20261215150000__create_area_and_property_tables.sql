-- Move ULB-specific Area and RLProperty masters from MDMS to PostgreSQL

CREATE SEQUENCE IF NOT EXISTS public.seq_eg_rl_property_id
    INCREMENT 1
    START 1
    MINVALUE 1
    MAXVALUE 9223372036854775807
    CACHE 1;

CREATE TABLE IF NOT EXISTS public.eg_rl_area
(
    id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    tenant_id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    code character varying(256) COLLATE pg_catalog."default" NOT NULL,
    name character varying(256) COLLATE pg_catalog."default" NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    additional_details jsonb,
    created_time bigint NOT NULL,
    created_by character varying(128) COLLATE pg_catalog."default" NOT NULL,
    lastmodified_time bigint,
    lastmodified_by character varying(128) COLLATE pg_catalog."default",
    CONSTRAINT pk_eg_rl_area PRIMARY KEY (id),
    CONSTRAINT uk_eg_rl_area_tenant_code UNIQUE (tenant_id, code)
);

CREATE INDEX IF NOT EXISTS idx_eg_rl_area_tenant_id
    ON public.eg_rl_area USING btree (tenant_id COLLATE pg_catalog."default" ASC NULLS LAST);

CREATE INDEX IF NOT EXISTS idx_eg_rl_area_tenant_active
    ON public.eg_rl_area USING btree (tenant_id COLLATE pg_catalog."default" ASC NULLS LAST, is_active ASC NULLS LAST);


CREATE TABLE IF NOT EXISTS public.eg_rl_property
(
    id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    property_id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    tenant_id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    property_name character varying(256) COLLATE pg_catalog."default" NOT NULL,
    allotment_type character varying(64) COLLATE pg_catalog."default",
    property_size_or_area numeric(12,2),
    address character varying(512) COLLATE pg_catalog."default",
    area_code character varying(256) COLLATE pg_catalog."default",
    latitude double precision,
    longitude double precision,
    property_image character varying(512) COLLATE pg_catalog."default",
    base_rent character varying(64) COLLATE pg_catalog."default",
    security_deposit character varying(64) COLLATE pg_catalog."default",
    type character varying(128) COLLATE pg_catalog."default",
    fees_period_cycle character varying(64) COLLATE pg_catalog."default",
    penalty_type character varying(64) COLLATE pg_catalog."default",
    penalty_rate numeric(10,2),
    penalty_flat_amount numeric(12,2),
    is_active boolean NOT NULL DEFAULT true,
    additional_details jsonb,
    created_time bigint NOT NULL,
    created_by character varying(128) COLLATE pg_catalog."default" NOT NULL,
    lastmodified_time bigint,
    lastmodified_by character varying(128) COLLATE pg_catalog."default",
    CONSTRAINT pk_eg_rl_property PRIMARY KEY (id),
    CONSTRAINT uk_eg_rl_property_tenant_propid UNIQUE (tenant_id, property_id),
    CONSTRAINT fk_eg_rl_property_area FOREIGN KEY (tenant_id, area_code)
        REFERENCES public.eg_rl_area (tenant_id, code) MATCH SIMPLE
        ON UPDATE CASCADE
        ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_eg_rl_property_tenant_id
    ON public.eg_rl_property USING btree (tenant_id COLLATE pg_catalog."default" ASC NULLS LAST);

CREATE INDEX IF NOT EXISTS idx_eg_rl_property_tenant_area
    ON public.eg_rl_property USING btree (tenant_id COLLATE pg_catalog."default" ASC NULLS LAST, area_code COLLATE pg_catalog."default" ASC NULLS LAST);

CREATE INDEX IF NOT EXISTS idx_eg_rl_property_tenant_allotment_type
    ON public.eg_rl_property USING btree (tenant_id COLLATE pg_catalog."default" ASC NULLS LAST, allotment_type COLLATE pg_catalog."default" ASC NULLS LAST);


CREATE TABLE IF NOT EXISTS public.eg_rl_property_rent_period
(
    id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    property_pk_id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    tenant_id character varying(128) COLLATE pg_catalog."default" NOT NULL,
    from_period character varying(64) COLLATE pg_catalog."default" NOT NULL,
    to_period character varying(64) COLLATE pg_catalog."default",
    rent numeric(14,2) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    created_time bigint NOT NULL,
    created_by character varying(128) COLLATE pg_catalog."default" NOT NULL,
    lastmodified_time bigint,
    lastmodified_by character varying(128) COLLATE pg_catalog."default",
    CONSTRAINT pk_eg_rl_property_rent_period PRIMARY KEY (id),
    CONSTRAINT fk_eg_rl_property_rent_period_prop FOREIGN KEY (property_pk_id)
        REFERENCES public.eg_rl_property (id) MATCH SIMPLE
        ON UPDATE NO ACTION
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_eg_rl_property_rent_period_prop_id
    ON public.eg_rl_property_rent_period USING btree (property_pk_id COLLATE pg_catalog."default" ASC NULLS LAST);
