package org.egov.report.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.encryption.EncryptionService;
import org.egov.encryption.audit.AuditService;
import org.egov.report.repository.ReportRepository;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.ReportRequest;
import org.egov.swagger.model.SourceColumn;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Shared helper for executing report queries, decrypting PII fields, auditing decryption,
 * and transforming result maps into ordered tabular rows.
 */
@Slf4j
@Component
public class ReportDataHelper {

    private final ReportRepository reportRepository;
    private final EncryptionService encryptionService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    @Value("${report.decryption.batch.size:2000}")
    private int decryptionBatchSize;

    @Autowired
    public ReportDataHelper(ReportRepository reportRepository,
                            EncryptionService encryptionService,
                            AuditService auditService,
                            ObjectMapper objectMapper) {
        this.reportRepository = reportRepository;
        this.encryptionService = encryptionService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    /**
     * Fetches report rows from the repository and decrypts PII columns when configured.
     */
    public List<Map<String, Object>> fetchAndDecryptRows(ReportRequest reportRequest,
                                                           ReportDefinition reportDefinition,
                                                           String authToken,
                                                           boolean applyPagination) {
        return fetchAndDecryptRows(reportRequest, reportDefinition, authToken, applyPagination, false);
    }

    /**
     * Fetches report rows with optional async timeout and decrypts PII columns in batches.
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fetchAndDecryptRows(ReportRequest reportRequest,
                                                           ReportDefinition reportDefinition,
                                                           String authToken,
                                                           boolean applyPagination,
                                                           boolean useAsyncTimeout) {
        List<Map<String, Object>> maps = reportRepository.getData(
                reportRequest, reportDefinition, authToken, applyPagination, useAsyncTimeout);
        RequestInfo requestInfo = reportRequest.getRequestInfo();
        if (reportDefinition.getdecryptionPathId() != null
                && requestInfo != null
                && requestInfo.getUserInfo() != null
                && maps != null
                && !maps.isEmpty()) {
            try {
                User userInfo = copyAndEnrichUserInfo(requestInfo.getUserInfo());
                int batchSize = decryptionBatchSize > 0 ? decryptionBatchSize : 2000;
                if (maps.size() <= batchSize) {
                    maps = encryptionService.decryptJson(maps, reportDefinition.getdecryptionPathId(), userInfo, Map.class);
                } else {
                    List<Map<String, Object>> decryptedAll = new ArrayList<>(maps.size());
                    for (int start = 0; start < maps.size(); start += batchSize) {
                        int end = Math.min(start + batchSize, maps.size());
                        List<Map<String, Object>> batch = new ArrayList<>(maps.subList(start, end));
                        List<Map<String, Object>> decryptedBatch = encryptionService.decryptJson(
                                batch, reportDefinition.getdecryptionPathId(), userInfo, Map.class);
                        if (decryptedBatch != null) {
                            decryptedAll.addAll(decryptedBatch);
                        }
                    }
                    maps = decryptedAll;
                }
                auditDecryptRequest(maps, reportDefinition.getdecryptionPathId(), requestInfo.getUserInfo());
            } catch (IOException e) {
                log.error("IO exception while decrypting report: " + e.getMessage());
                throw new CustomException("REPORT_DECRYPTION_ERROR", "Error while decrypting report data");
            }
        }
        return maps;
    }

    /**
     * Projects raw result maps into ordered row lists matching the ReportDefinition sourceColumns.
     */
    @SuppressWarnings("unchecked")
    public List<List<Object>> extractTabularRows(List<SourceColumn> columns, List<Map<String, Object>> maps) {
        List<List<Object>> rows = new ArrayList<>();
        if (maps == null || columns == null) {
            return rows;
        }

        for (Map<String, Object> map : maps) {
            List<Object> row = new ArrayList<>();
            Map<String, Object> caseInsensitiveMap = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            if (map != null) {
                caseInsensitiveMap.putAll(map);
            }
            for (SourceColumn sourceColm : columns) {
                String colName = sourceColm.getName();
                if (sourceColm.getType() != null
                        && "stringarray".equals(sourceColm.getType().toString())
                        && caseInsensitiveMap.get(colName) != null) {
                    List<String> stringList = (List<String>) caseInsensitiveMap.get(colName);
                    row.add(StringUtils.join(stringList, ", "));
                } else {
                    row.add(caseInsensitiveMap.get(colName));
                }
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * Audits PII decryption events against the configured decryptionPathId.
     */
    public void auditDecryptRequest(List<Map<String, Object>> maps, String decryptionPathId, User userInfo) {
        String purpose = "Report";

        ObjectNode abacParams = objectMapper.createObjectNode();
        abacParams.set("key", TextNode.valueOf(decryptionPathId));

        List<String> decryptedEntityUuid = new ArrayList<>();
        for (Map<String, Object> map : maps) {
            if (map != null && map.containsKey("uuid")) {
                decryptedEntityUuid.add((String) map.get("uuid"));
            }
        }

        ObjectNode auditData = objectMapper.createObjectNode();
        auditData.set("entityType", TextNode.valueOf(User.class.getName()));
        auditData.set("decryptedEntityIds", objectMapper.valueToTree(decryptedEntityUuid));
        auditService.audit(userInfo.getUuid(), System.currentTimeMillis(), purpose, abacParams, auditData);
    }

    /**
     * Creates a defensive copy of UserInfo enriched with a role derived from user type when missing.
     */
    public User copyAndEnrichUserInfo(User userInfo) {
        List<Role> newRoleList = new ArrayList<>();
        if (userInfo.getRoles() != null) {
            for (Role role : userInfo.getRoles()) {
                Role newRole = Role.builder()
                        .code(role.getCode())
                        .name(role.getName())
                        .id(role.getId())
                        .build();
                newRoleList.add(newRole);
            }
        }

        boolean hasTypeRole = newRoleList.stream()
                .anyMatch(role -> role.getCode() != null
                        && userInfo.getType() != null
                        && role.getCode().equalsIgnoreCase(userInfo.getType()));
        if (!hasTypeRole) {
            Role roleFromType = Role.builder()
                    .code(userInfo.getType())
                    .name(userInfo.getType())
                    .build();
            newRoleList.add(roleFromType);
        }

        return User.builder()
                .id(userInfo.getId())
                .userName(userInfo.getUserName())
                .name(userInfo.getName())
                .type(userInfo.getType())
                .mobileNumber(userInfo.getMobileNumber())
                .emailId(userInfo.getEmailId())
                .roles(newRoleList)
                .tenantId(userInfo.getTenantId())
                .uuid(userInfo.getUuid())
                .build();
    }
}
