package org.egov.pgr.repository;

import lombok.extern.slf4j.Slf4j;
import org.egov.pgr.utils.PGRConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SwachhataRetryRepository - queries eg_pgr_service for Swachhata complaint ID lookups
 * and pending records where swachhata_complaint_id is missing.
 */
@Repository
@Slf4j
public class SwachhataRetryRepository {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * Returns active service requests missing a Swachhata complaint ID.
     */
    public List<Map<String, Object>> fetchPendingSwachhataServiceRequests(
            String serviceRequestId, String tenantId, Long fromDate, Integer limit, Integer offset) {

        StringBuilder query = new StringBuilder(
                "SELECT servicerequestid, tenantid, accountid, phone, servicecode, createdtime " +
                "FROM eg_pgr_service " +
                "WHERE (swachhata_complaint_id IS NULL OR swachhata_complaint_id = '') " +
                "  AND active = true "
        );

        List<Object> params = new ArrayList<>();

        if (serviceRequestId != null && !serviceRequestId.trim().isEmpty()) {
            query.append(" AND servicerequestid = ? ");
            params.add(serviceRequestId.trim());
        }

        if (tenantId != null && !tenantId.trim().isEmpty()) {
            query.append(" AND tenantid = ? ");
            params.add(tenantId.trim());
        } else {
            query.append(" AND tenantid != ? ");
            params.add(PGRConstants.TEST_TENANT);
        }

        if (fromDate != null && fromDate > 0) {
            query.append(" AND createdtime >= ? ");
            params.add(fromDate);
        }

        query.append(" ORDER BY createdtime DESC ");

        int queryLimit = (limit != null && limit > 0 && limit <= 1000) ? limit : 500;
        int queryOffset = (offset != null && offset >= 0) ? offset : 0;

        query.append(" LIMIT ? OFFSET ? ");
        params.add(queryLimit);
        params.add(queryOffset);

        log.info("Fetching pending Swachhata records: SQL=[{}] params={}", query, params);
        try {
            List<Map<String, Object>> result = jdbcTemplate.queryForList(query.toString(), params.toArray());
            log.info("Pending Swachhata records found: {}", result.size());
            return result;
        } catch (Exception e) {
            log.error("Error fetching pending Swachhata service requests: {}", e.getMessage(), e);
            throw e;
        }
    }

    /**
     * Looks up basic info including swachhata_complaint_id for a single serviceRequestId.
     */
    public Map<String, Object> findServiceRequestSummary(String serviceRequestId) {
        if (serviceRequestId == null || serviceRequestId.trim().isEmpty()) {
            return null;
        }
        String sql = "SELECT servicerequestid, tenantid, accountid, phone, servicecode, swachhata_complaint_id, createdtime " +
                "FROM eg_pgr_service WHERE servicerequestid = ? LIMIT 1";
        try {
            List<Map<String, Object>> list = jdbcTemplate.queryForList(sql, serviceRequestId.trim());
            return (list != null && !list.isEmpty()) ? list.get(0) : null;
        } catch (Exception e) {
            log.error("Error querying eg_pgr_service for serviceRequestId={}: {}", serviceRequestId, e.getMessage());
            return null;
        }
    }

    /**
     * Fetches active Swachhata vendor_name and access_key for a tenant from swach_vendor_mapping.
     */
    public Map<String, String> findActiveVendorCredentials(String tenantId) {
        if (tenantId == null || tenantId.trim().isEmpty()) {
            return null;
        }
        String sql = "SELECT vendor_name, access_key FROM swach_vendor_mapping " +
                "WHERE LOWER(TRIM(tenantid)) = LOWER(TRIM(?)) AND active = true LIMIT 1";
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, tenantId.trim());
            if (rows == null || rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.get(0);
            String vendorName = row.get("vendor_name") != null ? String.valueOf(row.get("vendor_name")).trim() : "";
            String accessKey = row.get("access_key") != null ? String.valueOf(row.get("access_key")).trim() : "";
            if (vendorName.isEmpty() || accessKey.isEmpty()) {
                return null;
            }
            Map<String, String> creds = new java.util.HashMap<>();
            creds.put("vendor_name", vendorName);
            creds.put("access_key", accessKey);
            return creds;
        } catch (Exception e) {
            log.error("Error querying swach_vendor_mapping for tenantId={}: {}", tenantId, e.getMessage());
            return null;
        }
    }
}
