package org.egov.report.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Audit record representing an async large-report email dispatch.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReportEmailLog {

    private String id;
    private String tenantId;
    private String moduleName;
    private String reportName;
    private String recipientEmail;
    private String userUuid;
    private String userName;
    private String userType;
    private String fromDate;
    private String toDate;
    private Integer rowCount;
    private String fileName;
    private Long attachmentSizeBytes;
    private Boolean compressed;
    private String status;
    private String errorMessage;
    private String searchParamsJson;
    private Long createdTime;
    private Long completedTime;
    private String cacheKey;
    private String fileStoreId;
    private String fileStoreUrl;
    private Long expiresAt;
}
