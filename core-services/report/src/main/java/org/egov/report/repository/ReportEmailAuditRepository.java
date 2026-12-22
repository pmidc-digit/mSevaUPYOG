package org.egov.report.repository;

import lombok.extern.slf4j.Slf4j;
import org.egov.report.model.ReportEmailLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.annotation.PostConstruct;

/**
 * Persists audit records for asynchronous report email dispatches into eg_report_email_log.
 * All DB operations are fault-isolated so audit failures never disrupt report delivery.
 */
@Slf4j
@Repository
public class ReportEmailAuditRepository {

    private static final String INSERT_SQL =
            "INSERT INTO eg_report_email_log "
                    + "(id, tenant_id, module_name, report_name, recipient_email, user_uuid, user_name, user_type, "
                    + "from_date, to_date, status, search_params_json, created_time) "
                    + "VALUES (:id, :tenantId, :moduleName, :reportName, :recipientEmail, :userUuid, :userName, :userType, "
                    + ":fromDate, :toDate, :status, :searchParamsJson, :createdTime)";

    private static final String UPDATE_SQL =
            "UPDATE eg_report_email_log SET "
                    + "row_count = :rowCount, "
                    + "file_name = :fileName, "
                    + "attachment_size_bytes = :attachmentSizeBytes, "
                    + "compressed = :compressed, "
                    + "status = :status, "
                    + "error_message = :errorMessage, "
                    + "completed_time = :completedTime "
                    + "WHERE id = :id";

    private final JdbcTemplate jdbcTemplate;
    private NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    @Autowired
    public ReportEmailAuditRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    private void init() {
        if (jdbcTemplate != null) {
            this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
        }
    }

    /**
     * Inserts the initial QUEUED audit log row before async processing begins.
     */
    public void saveQueuedLog(ReportEmailLog emailLog) {
        if (emailLog == null || namedParameterJdbcTemplate == null) {
            return;
        }
        try {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("id", emailLog.getId())
                    .addValue("tenantId", emailLog.getTenantId())
                    .addValue("moduleName", emailLog.getModuleName())
                    .addValue("reportName", emailLog.getReportName())
                    .addValue("recipientEmail", emailLog.getRecipientEmail())
                    .addValue("userUuid", emailLog.getUserUuid())
                    .addValue("userName", emailLog.getUserName())
                    .addValue("userType", emailLog.getUserType())
                    .addValue("fromDate", emailLog.getFromDate())
                    .addValue("toDate", emailLog.getToDate())
                    .addValue("status", emailLog.getStatus())
                    .addValue("searchParamsJson", emailLog.getSearchParamsJson())
                    .addValue("createdTime", emailLog.getCreatedTime());
            namedParameterJdbcTemplate.update(INSERT_SQL, params);
        } catch (Exception ex) {
            log.error("Failed to insert queued report email audit log (id={}): {}", emailLog.getId(), ex.getMessage());
        }
    }

    /**
     * Updates the audit log row with final outcome (SENT, SKIPPED, or FAILED) and attachment metadata.
     */
    public void updateLogOutcome(String logId,
                                 String status,
                                 Integer rowCount,
                                 String fileName,
                                 Long attachmentSizeBytes,
                                 Boolean compressed,
                                 String errorMessage) {
        if (logId == null || namedParameterJdbcTemplate == null) {
            return;
        }
        try {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("id", logId)
                    .addValue("rowCount", rowCount)
                    .addValue("fileName", fileName)
                    .addValue("attachmentSizeBytes", attachmentSizeBytes)
                    .addValue("compressed", compressed != null ? compressed : Boolean.FALSE)
                    .addValue("status", status)
                    .addValue("errorMessage", errorMessage)
                    .addValue("completedTime", System.currentTimeMillis());
            namedParameterJdbcTemplate.update(UPDATE_SQL, params);
        } catch (Exception ex) {
            log.error("Failed to update report email audit log (id={}, status={}): {}", logId, status, ex.getMessage());
        }
    }
}
