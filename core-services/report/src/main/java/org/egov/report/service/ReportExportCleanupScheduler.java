package org.egov.report.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.report.repository.ReportEmailAuditRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Periodically removes expired temporary Excel exports from MinIO via egov-filestore /_delete
 * and clears filestore pointers in eg_report_email_log while retaining full email audit history.
 */
@Slf4j
@Service
public class ReportExportCleanupScheduler {

    private final ReportEmailAuditRepository auditRepository;
    private final RestTemplate restTemplate;

    @Value("${report.cleanup.enabled:false}")
    private boolean cleanupEnabled;

    @Value("${report.filestore.enabled:false}")
    private boolean filestoreEnabled;

    @Value("${report.cleanup.batch.size:100}")
    private int cleanupBatchSize;

    @Value("${egov.filestore.host:http://egov-filestore.egov:8080}")
    private String filestoreHost;

    @Value("${egov.filestore.delete.endpoint:/filestore/v1/files/_delete}")
    private String filestoreDeleteEndpoint;

    @Value("${report.filestore.delete.user.uuid:42cc4e}")
    private String deleteUserUuid;

    @Value("${report.filestore.delete.user.id:111111}")
    private Long deleteUserId;

    @Value("${report.filestore.delete.role.code:SYSTEM}")
    private String deleteRoleCode;

    @Autowired
    public ReportExportCleanupScheduler(ReportEmailAuditRepository auditRepository, RestTemplate restTemplate) {
        this.auditRepository = auditRepository;
        this.restTemplate = restTemplate;
    }

    @Scheduled(cron = "${report.cleanup.cron:0 0 2 * * *}", zone = "${id.timezone:Asia/Kolkata}")
    public void cleanupExpiredReportExports() {
        if (!cleanupEnabled || !filestoreEnabled || auditRepository == null || StringUtils.isBlank(filestoreHost)) {
            return;
        }
        long now = System.currentTimeMillis();
        int batchLimit = cleanupBatchSize > 0 ? cleanupBatchSize : 100;
        Map<String, List<String>> expiredByTenant = auditRepository.findExpiredFileStoreIdsByTenant(now, batchLimit);
        if (expiredByTenant == null || expiredByTenant.isEmpty()) {
            return;
        }

        String baseHost = StringUtils.stripEnd(filestoreHost, "/");
        String deleteUrl = baseHost + filestoreDeleteEndpoint;

        for (Map.Entry<String, List<String>> entry : expiredByTenant.entrySet()) {
            String tenantId = entry.getKey();
            List<String> fileStoreIds = entry.getValue();
            if (StringUtils.isBlank(tenantId) || fileStoreIds == null || fileStoreIds.isEmpty()) {
                continue;
            }
            try {
                Map<String, Object> body = new HashMap<>();
                body.put("RequestInfo", buildSystemRequestInfo(tenantId));
                body.put("tenantId", tenantId);
                body.put("fileStoreIds", fileStoreIds);

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                restTemplate.postForObject(deleteUrl, new HttpEntity<>(body, headers), String.class);

                int cleared = auditRepository.clearExpiredFileReferences(tenantId, fileStoreIds, now);
                log.info("Cleaned up {} expired report export(s) in filestore and cleared {} audit references for tenant {}",
                        fileStoreIds.size(), cleared, tenantId);
            } catch (Exception ex) {
                log.warn("Failed to clean up expired report exports for tenant {}: {}", tenantId, ex.getMessage());
            }
        }
    }

    private RequestInfo buildSystemRequestInfo(String tenantId) {
        Role role = Role.builder()
                .code(StringUtils.defaultIfBlank(deleteRoleCode, "SYSTEM"))
                .name(StringUtils.defaultIfBlank(deleteRoleCode, "SYSTEM"))
                .tenantId(tenantId)
                .build();
        User user = User.builder()
                .id(deleteUserId != null ? deleteUserId : 111111L)
                .uuid(StringUtils.defaultIfBlank(deleteUserUuid, "42cc4e"))
                .type("SYSTEM")
                .tenantId(tenantId)
                .roles(Collections.singletonList(role))
                .build();
        return RequestInfo.builder().userInfo(user).build();
    }
}
