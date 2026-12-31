CREATE TABLE IF NOT EXISTS eg_invest_punjab_status (
    id                        VARCHAR(64) PRIMARY KEY,
    businessservice           VARCHAR(64),
    tenantid                  VARCHAR(64),
    ipin                      VARCHAR(64) NOT NULL,
    appid                     VARCHAR(64) NOT NULL,
    statusid                  INTEGER,
    statusdesc                VARCHAR(256),
    comments                  TEXT,
    sendername                VARCHAR(256),
    senderdesignation         VARCHAR(256),
    receivername              VARCHAR(256),
    receiverdesignation       VARCHAR(256),
    clearanceissuedon         VARCHAR(64),
    clearanceexpiredon        VARCHAR(64),
    licenseno                 VARCHAR(128),
    clearancefile             TEXT,
    statusdate                VARCHAR(64),
    integrationsource         VARCHAR(32),
    deemedapproval            VARCHAR(16),
    intappid                  VARCHAR(128),
    processdays               INTEGER,
    appactionlogid            INTEGER,
    actionslno                INTEGER,
    totalactionsonapplication INTEGER,
    response                  TEXT,
    createdby                 VARCHAR(64),
    lastmodifiedby            VARCHAR(64),
    createdtime               BIGINT NOT NULL,
    lastmodifiedtime          BIGINT NOT NULL,
    CONSTRAINT uk_invest_punjab_ipin_appid UNIQUE (ipin, appid)
);

CREATE INDEX IF NOT EXISTS idx_ip_status_businessservice ON eg_invest_punjab_status (businessservice);
CREATE INDEX IF NOT EXISTS idx_ip_status_intappid ON eg_invest_punjab_status (intappid);
CREATE INDEX IF NOT EXISTS idx_ip_status_statusid ON eg_invest_punjab_status (statusid);
