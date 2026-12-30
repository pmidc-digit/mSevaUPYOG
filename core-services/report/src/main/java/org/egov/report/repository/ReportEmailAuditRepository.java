package org.egov.report.repository;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.egov.report.model.ReportEmailLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persists audit records and temporary filestore cache pointers for async report email exports
 * in eg_report_email_log. All DB operations are fault-isolated so audit/cache failures never block delivery.
 */
@Slf4j
@Repository
public class ReportEmailAuditRepository {

    private static final String INSERT_SQL =
            "INSERT INTO eg_report_email_log "
                    + "(id, tenant_id, module_name, report_name, recipient_email, user_uuid, user_name, user_type, "
                    + "from_date, to_date, status, search_params_json, created_time, cache_key) "
                    + "VALUES (:id, :tenantId, :moduleName, :reportName, :recipientEmail, :userUuid, :userName, :userType, "
                    + ":fromDate, :toDate, :status, :searchParamsJson, :createdTime, :cacheKey)";

    private static final String UPDATE_SQL =
            "UPDATE eg_report_email_log SET "
                    + "row_count = :rowCount, "
                    + "file_name = :fileName, "
                    + "attachment_size_bytes = :attachmentSizeBytes, "
                    + "compressed = :compressed, "
                    + "status = :status, "
                    + "error_message = :errorMessage, "
                    + "completed_time = :completedTime, "
                    + "cache_key = COALESCE(:cacheKey, cache_key), "
                    + "file_store_id = :fileStoreId, "
                    + "file_store_url = :fileStoreUrl, "
                    + "expires_at = :expiresAt "
                    + "WHERE id = :id";

    private static final String FIND_CACHED_SQL =
            "SELECT tenant_id, file_store_id, file_store_url, file_name, row_count, expires_at "
                    + "FROM eg_report_email_log "
                    + "WHERE cache_key = :cacheKey "
                    + "AND status = 'SENT' "
                    + "AND file_store_id IS NOT NULL "
                    + "AND expires_at IS NOT NULL "
                    + "AND expires_at > :now "
                    + "ORDER BY completed_time DESC "
                    + "LIMIT 1";

    private static final String FIND_EXPIRED_FILES_SQL =
            "SELECT DISTINCT l.tenant_id, l.file_store_id "
                    + "FROM eg_report_email_log l "
                    + "WHERE l.file_store_id IS NOT NULL "
                    + "AND l.expires_at IS NOT NULL "
                    + "AND l.expires_at < :now "
                    + "AND NOT EXISTS ("
                    + "    SELECT 1 FROM eg_report_email_log active "
                    + "    WHERE active.file_store_id = l.file_store_id "
                    + "    AND active.expires_at IS NOT NULL "
                    + "    AND active.expires_at >= :now"
                    + ") "
                    + "LIMIT :batchLimit";

    private static final String CLEAR_EXPIRED_REFS_SQL =
            "UPDATE eg_report_email_log "
                    + "SET file_store_id = NULL, file_store_url = NULL "
                    + "WHERE tenant_id = :tenantId "
                    + "AND file_store_id IN (:fileStoreIds) "
                    + "AND expires_at IS NOT NULL "
                    + "AND expires_at < :now";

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
                    .addValue("createdTime", emailLog.getCreatedTime())
                    .addValue("cacheKey", emailLog.getCacheKey());
            namedParameterJdbcTemplate.update(INSERT_SQL, params);
        } catch (Exception ex) {
            log.error("Failed to insert queued report email audit log (id={}): {}", emailLog.getId(), ex.getMessage());
        }
    }

    /**
     * Updates the audit log row with final outcome and optional cached filestore metadata.
     */
    public void updateLogOutcome(String logId,
                                 String status,
                                 Integer rowCount,
                                 String fileName,
                                 Long attachmentSizeBytes,
                                 Boolean compressed,
                                 String errorMessage) {
        updateLogOutcome(logId, status, rowCount, fileName, attachmentSizeBytes, compressed,
                errorMessage, null, null, null, null);
    }

    /**
     * Updates the audit log row with final outcome, attachment metadata, and temporary filestore pointers.
     */
    public void updateLogOutcome(String logId,
                                 String status,
                                 Integer rowCount,
                                 String fileName,
                                 Long attachmentSizeBytes,
                                 Boolean compressed,
                                 String errorMessage,
                                 String cacheKey,
                                 String fileStoreId,
                                 String fileStoreUrl,
                                 Long expiresAt) {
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
                    .addValue("completedTime", System.currentTimeMillis())
                    .addValue("cacheKey", cacheKey)
                    .addValue("fileStoreId", fileStoreId)
                    .addValue("fileStoreUrl", fileStoreUrl)
                    .addValue("expiresAt", expiresAt);
            namedParameterJdbcTemplate.update(UPDATE_SQL, params);
        } catch (Exception ex) {
            log.error("Failed to update report email audit log (id={}, status={}): {}", logId, status, ex.getMessage());
        }
    }

    /**
     * Finds the newest non-expired filestore export matching the canonical request cacheKey.
     */
    public CachedExport findValidCachedExport(String cacheKey, long nowMillis) {
        if (cacheKey == null || cacheKey.trim().isEmpty() || namedParameterJdbcTemplate == null) {
            return null;
        }
        try {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("cacheKey", cacheKey)
                    .addValue("now", nowMillis);
            List<Map<String, Object>> rows = namedParameterJdbcTemplate.queryForList(FIND_CACHED_SQL, params);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.get(0);
            Object countObj = row.get("row_count");
            Object expObj = row.get("expires_at");
            return new CachedExport(
                    row.get("tenant_id") != null ? String.valueOf(row.get("tenant_id")) : null,
                    row.get("file_store_id") != null ? String.valueOf(row.get("file_store_id")) : null,
                    row.get("file_store_url") != null ? String.valueOf(row.get("file_store_url")) : null,
                    row.get("file_name") != null ? String.valueOf(row.get("file_name")) : null,
                    countObj instanceof Number ? ((Number) countObj).intValue() : null,
                    expObj instanceof Number ? ((Number) expObj).longValue() : null
            );
        } catch (Exception ex) {
            log.warn("Failed to query cached report export for key {}: {}", cacheKey, ex.getMessage());
            return null;
        }
    }

    /**
     * Returns expired filestore IDs grouped by tenantId whose references are all past expiresAt.
     */
    public Map<String, List<String>> findExpiredFileStoreIdsByTenant(long nowMillis, int batchLimit) {
        if (namedParameterJdbcTemplate == null || batchLimit <= 0) {
            return Collections.emptyMap();
        }
        try {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("now", nowMillis)
                    .addValue("batchLimit", batchLimit);
            List<Map<String, Object>> rows = namedParameterJdbcTemplate.queryForList(FIND_EXPIRED_FILES_SQL, params);
            Map<String, List<String>> grouped = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                Object tenantObj = row.get("tenant_id");
                Object fsIdObj = row.get("file_store_id");
                if (tenantObj != null && fsIdObj != null) {
                    grouped.computeIfAbsent(String.valueOf(tenantObj), k -> new ArrayList<>())
                            .add(String.valueOf(fsIdObj));
                }
            }
            return grouped;
        } catch (Exception ex) {
            log.warn("Failed to query expired report filestore IDs: {}", ex.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * Clears expired filestore pointers in eg_report_email_log while retaining the audit record.
     */
    public int clearExpiredFileReferences(String tenantId, List<String> fileStoreIds, long nowMillis) {
        if (namedParameterJdbcTemplate == null || tenantId == null || fileStoreIds == null || fileStoreIds.isEmpty()) {
            return 0;
        }
        try {
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("tenantId", tenantId)
                    .addValue("fileStoreIds", fileStoreIds)
                    .addValue("now", nowMillis);
            return namedParameterJdbcTemplate.update(CLEAR_EXPIRED_REFS_SQL, params);
        } catch (Exception ex) {
            log.warn("Failed to clear expired filestore pointers for tenant {}: {}", tenantId, ex.getMessage());
            return 0;
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CachedExport {
        private String tenantId;
        private String fileStoreId;
        private String fileStoreUrl;
        private String fileName;
        private Integer rowCount;
        private Long expiresAt;
    }
}
