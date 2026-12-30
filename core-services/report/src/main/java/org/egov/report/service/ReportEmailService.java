package org.egov.report.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.dhatim.fastexcel.BorderStyle;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.domain.model.RequestInfoWrapper;
import org.egov.report.model.Email;
import org.egov.report.model.EmailAttachment;
import org.egov.report.model.EmailRequest;
import org.egov.report.model.ReportEmailLog;
import org.egov.report.repository.ReportEmailAuditRepository;
import org.egov.report.repository.ReportEmailAuditRepository.CachedExport;
import org.egov.swagger.model.ColumnDetail.TypeEnum;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.ReportRequest;
import org.egov.swagger.model.SearchParam;
import org.egov.swagger.model.SourceColumn;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Handles detection of large report date ranges (> configured days), asynchronous CSV generation,
 * conditional ZIP compression above threshold, localized template resolution, and direct Kafka email dispatch.
 */
@Slf4j
@Service
public class ReportEmailService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private static final Pattern UNSAFE_EMAIL_CHARS_PATTERN =
            Pattern.compile("[\\r\\n\\x00<>;'\"\\\\]");

    private static final Set<String> EMAIL_TRIGGER_PARAM_NAMES = new HashSet<>(
            Arrays.asList("isemail", "is_email", "sendmail", "send_mail", "sendemail", "send_email"));

    private static final Set<String> NON_CACHE_KEY_PARAM_NAMES = new HashSet<>(
            Arrays.asList("isemail", "is_email", "sendmail", "send_mail", "sendemail", "send_email",
                    "email", "emailid", "limit", "offset", "forcerefresh", "force_refresh"));

    private static final Set<String> FROM_DATE_PARAM_NAMES = new HashSet<>(
            Arrays.asList("fromdate", "from_date", "startdate", "start_date"));

    private static final Set<String> TO_DATE_PARAM_NAMES = new HashSet<>(
            Arrays.asList("todate", "to_date", "enddate", "end_date"));

    private static final List<DateTimeFormatter> SUPPORTED_DATE_FORMATTERS = Arrays.asList(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")
    );

    private static final String DEFAULT_LOCALE = "en_IN";
    private static final String CITIZEN_TYPE = "CITIZEN";
    private static final long BYTES_PER_MB = 1024L * 1024L;
    private static final long MILLIS_PER_DAY = 86_400_000L;
    private static final String CSV_MIME_TYPE = "text/csv";
    private static final String XLSX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String FILESTORE_XLSX_MIME_TYPE = "application/x-tika-ooxml";
    private static final String LOGO_CONTENT_ID = "msevaLogo";
    private static final DateTimeFormatter EXCEL_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter EXCEL_DATETIME_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

    private final ReportDataHelper reportDataHelper;
    private final RestTemplate restTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ReportEmailAuditRepository auditRepository;
    private final ObjectMapper objectMapper;

    @Value("${report.max.inline.days:15}")
    private long maxInlineDays;

    @Value("${report.max.export.days:180}")
    private long maxExportDays;

    @Value("${report.email.enabled:false}")
    private boolean emailEnabled;

    @Value("${report.email.format:xlsx}")
    private String exportFormat;

    @Value("${report.email.compress.threshold.mb:5}")
    private long compressThresholdMb;

    @Value("${report.email.max.attachment.mb:15}")
    private long maxAttachmentMb;

    @Value("${id.timezone:UTC}")
    private String timezone;

    @Value("${kafka.topics.notification.email:org.egov.core.notification.email}")
    private String emailNotificationTopic;

    @Value("${egov.localization.host:http://egov-localization.egov:8080}")
    private String localizationHost;

    @Value("${egov.localization.context.path:/localization/messages/v1}")
    private String localizationContextPath;

    @Value("${egov.localization.search.endpoint:/_search}")
    private String localizationSearchEndpoint;

    @Value("${egov.localization.statelevel:true}")
    private boolean localizationStateLevel;

    @Value("${egov.localization.report.module:rainmaker-report}")
    private String localizationModule;

    @Value("${egov.localization.report.email.subject.code:REPORT_DATA_EMAIL_SUBJECT}")
    private String emailSubjectCode;

    @Value("${egov.localization.report.email.body.code:REPORT_DATA_EMAIL_BODY}")
    private String emailBodyCode;

    @Value("${egov.user.host:http://egov-user.egov:8080}")
    private String userHost;

    @Value("${egov.user.search.endpoint:/user/_search}")
    private String userSearchEndpoint;

    @Value("${egov.ui.app.host:https://mseva.lgpunjab.gov.in/}")
    private String uiAppHost;

    @Value("${egov.ui.citizen.login.path:digit-ui/citizen/login}")
    private String citizenLoginPath;

    @Value("${egov.ui.employee.login.path:digit-ui/employee/user/login}")
    private String employeeLoginPath;

    @Value("${report.email.logo.url:https://mseva.lgpunjab.gov.in/digit-ui/mseva-punjab-logo.jpeg}")
    private String emailLogoUrl;

    @Value("${state.level.tenant.id:pb}")
    private String stateLevelTenantId;

    @Value("${report.email.max.recipients:5}")
    private int maxRecipients;

    @Value("${report.email.allowed.domains:}")
    private String allowedDomains;

    @Value("${report.filestore.enabled:false}")
    private boolean filestoreEnabled;

    @Value("${egov.filestore.host:http://egov-filestore.egov:8080}")
    private String filestoreHost;

    @Value("${egov.filestore.upload.endpoint:/filestore/v1/files}")
    private String filestoreUploadEndpoint;

    @Value("${egov.filestore.download.endpoint:/filestore/v1/files/id}")
    private String filestoreDownloadEndpoint;

    @Value("${egov.filestore.url.endpoint:/filestore/v1/files/url}")
    private String filestoreUrlEndpoint;

    @Value("${report.filestore.module:report-exports}")
    private String filestoreModule;

    @Value("${report.filestore.max.upload.mb:18}")
    private long filestoreMaxUploadMb;

    @Value("${report.cache.enabled:false}")
    private boolean cacheEnabled;

    @Value("${report.cache.retention.days:15}")
    private long retentionDays;

    @Value("${report.cache.skip.if.includes.today:true}")
    private boolean skipCacheIfIncludesToday;

    public ReportEmailService(ReportDataHelper reportDataHelper,
                              RestTemplate restTemplate,
                              KafkaTemplate<String, Object> kafkaTemplate) {
        this(reportDataHelper, restTemplate, kafkaTemplate, null, new ObjectMapper());
    }

    @Autowired
    public ReportEmailService(ReportDataHelper reportDataHelper,
                              RestTemplate restTemplate,
                              @Autowired(required = false) KafkaTemplate<String, Object> kafkaTemplate,
                              @Autowired(required = false) ReportEmailAuditRepository auditRepository,
                              ObjectMapper objectMapper) {
        this.reportDataHelper = reportDataHelper;
        this.restTemplate = restTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.auditRepository = auditRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public long getMaxInlineDays() {
        return maxInlineDays;
    }

    /**
     * Phase 2 trigger: returns true whenever report.email.enabled=true and caller sets
     * isEmail=true (or sendMail=true), regardless of date range length.
     */
    public boolean shouldSendEmail(ReportRequest reportRequest) {
        return emailEnabled && isSendMailRequested(reportRequest);
    }

    /**
     * Backward-compatible alias delegating to shouldSendEmail(ReportRequest).
     */
    public boolean isDateRangeExceedingMaxDays(ReportRequest reportRequest) {
        return shouldSendEmail(reportRequest);
    }

    /**
     * Checks whether the caller explicitly requested email delivery via ReportRequest.isEmail / sendMail
     * or a searchParam named isEmail / isemail / sendMail / sendmail / sendEmail / send_mail.
     */
    public boolean isSendMailRequested(ReportRequest reportRequest) {
        if (reportRequest == null) {
            return false;
        }
        if (reportRequest.getIsEmail() != null) {
            return Boolean.TRUE.equals(reportRequest.getIsEmail());
        }
        if (reportRequest.getSendMail() != null) {
            return Boolean.TRUE.equals(reportRequest.getSendMail());
        }
        if (reportRequest.getSearchParams() != null) {
            for (SearchParam param : reportRequest.getSearchParams()) {
                if (param != null && param.getName() != null && param.getInput() != null) {
                    String name = param.getName().trim().toLowerCase(Locale.ROOT);
                    if (EMAIL_TRIGGER_PARAM_NAMES.contains(name)) {
                        Object input = param.getInput();
                        if (input instanceof Boolean) {
                            return (Boolean) input;
                        }
                        return "true".equalsIgnoreCase(String.valueOf(input).trim());
                    }
                }
            }
        }
        return false;
    }

    /**
     * Validates that the requested date range does not exceed the configured maximum export cap.
     */
    public void validateExportDateRange(ReportRequest reportRequest) {
        if (maxExportDays <= 0 || reportRequest == null || CollectionUtils.isEmpty(reportRequest.getSearchParams())) {
            return;
        }
        DateSpan span = extractDateSpan(reportRequest.getSearchParams());
        if (span == null || span.fromDate == null || span.toDate == null) {
            return;
        }
        long daysBetween = ChronoUnit.DAYS.between(span.fromDate, span.toDate);
        if (daysBetween > maxExportDays) {
            throw new CustomException("DATE_RANGE_EXCEEDS_MAX_EXPORT_LIMIT",
                    "Requested date range (" + daysBetween + " days) exceeds maximum export limit of "
                            + maxExportDays + " days.");
        }
    }

    /**
     * Resolves and validates recipient email(s) (comma-separated allowed in payload emailId/searchParams)
     * with priority: payload emailId -> RequestInfo.userInfo.emailId -> egov-user /user/_search.
     * Enforces header-injection blocking, strict email syntax, max recipient cap, and optional domain allowlist.
     */
    public String resolveAndValidateRecipientEmail(ReportRequest reportRequest) {
        if (reportRequest == null || reportRequest.getRequestInfo() == null
                || reportRequest.getRequestInfo().getUserInfo() == null) {
            throw new CustomException("EMAIL_REQUIRED_FOR_LARGE_REPORT",
                    "Authenticated user information is required to send report emails.");
        }

        String payloadEmail = extractPayloadEmail(reportRequest);
        if (StringUtils.isNotBlank(payloadEmail)) {
            List<String> recipients = parseAndValidateRecipientList(payloadEmail);
            return String.join(", ", recipients);
        }

        String single = resolveAndValidateRecipientEmail(reportRequest.getRequestInfo(), reportRequest.getTenantId());
        List<String> recipients = parseAndValidateRecipientList(single);
        return String.join(", ", recipients);
    }

    /**
     * Splits, deduplicates, and strictly validates comma-separated recipient emails against header injection,
     * max recipient cap, and optional allowed domain allowlist.
     */
    public List<String> parseAndValidateRecipientList(String rawEmails) {
        if (StringUtils.isBlank(rawEmails)) {
            throw new CustomException("EMAIL_REQUIRED_FOR_LARGE_REPORT",
                    "At least one valid recipient email ID is required.");
        }
        if (UNSAFE_EMAIL_CHARS_PATTERN.matcher(rawEmails).find()) {
            throw new CustomException("INVALID_EMAIL_ID",
                    "Invalid control or header-injection characters detected in recipient email.");
        }

        String[] parts = rawEmails.split(",");
        Map<String, String> deduplicated = new LinkedHashMap<>();
        for (String part : parts) {
            String trimmed = part != null ? part.trim() : "";
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!hasValidEmail(trimmed)) {
                throw new CustomException("INVALID_EMAIL_ID",
                        "Invalid recipient email ID provided in report request: " + trimmed);
            }
            validateAllowedDomain(trimmed);
            deduplicated.putIfAbsent(trimmed.toLowerCase(Locale.ROOT), trimmed);
        }

        if (deduplicated.isEmpty()) {
            throw new CustomException("INVALID_EMAIL_ID", "No valid recipient email ID found in request.");
        }
        if (maxRecipients > 0 && deduplicated.size() > maxRecipients) {
            throw new CustomException("TOO_MANY_RECIPIENTS",
                    "Maximum " + maxRecipients + " recipients allowed per report email request.");
        }
        return new ArrayList<>(deduplicated.values());
    }

    private void validateAllowedDomain(String email) {
        if (StringUtils.isBlank(allowedDomains)) {
            return;
        }
        int atIdx = email.lastIndexOf('@');
        if (atIdx < 0 || atIdx == email.length() - 1) {
            throw new CustomException("INVALID_EMAIL_ID", "Invalid recipient email domain: " + email);
        }
        String domain = email.substring(atIdx + 1).toLowerCase(Locale.ROOT);
        for (String allowed : allowedDomains.split(",")) {
            String candidate = allowed != null ? allowed.trim().toLowerCase(Locale.ROOT) : "";
            if (candidate.isEmpty()) {
                continue;
            }
            if (domain.equals(candidate) || domain.endsWith("." + candidate)) {
                return;
            }
        }
        throw new CustomException("UNAUTHORIZED_EMAIL_DOMAIN",
                "Recipient email domain '" + domain + "' is not in allowed domains list.");
    }

    private String extractPayloadEmail(ReportRequest reportRequest) {
        if (StringUtils.isNotBlank(reportRequest.getEmailId())) {
            return reportRequest.getEmailId();
        }
        if (reportRequest.getSearchParams() != null) {
            for (SearchParam param : reportRequest.getSearchParams()) {
                if (param != null && param.getName() != null && param.getInput() != null) {
                    String name = param.getName().trim();
                    if ("emailId".equalsIgnoreCase(name) || "email".equalsIgnoreCase(name)) {
                        String val = String.valueOf(param.getInput()).trim();
                        if (StringUtils.isNotBlank(val)) {
                            return val;
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * Validates and resolves a valid recipient email from RequestInfo.userInfo or egov-user fallback.
     */
    public String resolveAndValidateRecipientEmail(RequestInfo requestInfo, String tenantId) {
        if (requestInfo == null || requestInfo.getUserInfo() == null) {
            throw new CustomException("EMAIL_REQUIRED_FOR_LARGE_REPORT",
                    "Date range exceeds " + maxInlineDays + " days. User email information is required.");
        }

        User userInfo = requestInfo.getUserInfo();
        if (hasValidEmail(userInfo.getEmailId())) {
            return userInfo.getEmailId().trim();
        }

        String lookedUpEmail = lookupEmailFromUserService(requestInfo, userInfo, tenantId);
        if (hasValidEmail(lookedUpEmail)) {
            return lookedUpEmail.trim();
        }

        throw new CustomException("EMAIL_REQUIRED_FOR_LARGE_REPORT",
                "Date range exceeds " + maxInlineDays + " days. A valid user email ID is required to send the report.");
    }

    /**
     * Records an initial QUEUED entry in eg_report_email_log before async processing begins.
     */
    public String recordQueuedEmailLog(ReportRequest reportRequest,
                                       ReportDefinition reportDefinition,
                                       String moduleName,
                                       String recipientEmail) {
        String logId = UUID.randomUUID().toString();
        if (!emailEnabled || !isSendMailRequested(reportRequest) || auditRepository == null) {
            return logId;
        }
        RequestInfo requestInfo = reportRequest != null ? reportRequest.getRequestInfo() : null;
        User userInfo = requestInfo != null ? requestInfo.getUserInfo() : null;
        DateSpan span = reportRequest != null && reportRequest.getSearchParams() != null
                ? extractDateSpan(reportRequest.getSearchParams()) : null;

        String searchParamsJson = null;
        try {
            if (reportRequest != null && reportRequest.getSearchParams() != null) {
                searchParamsJson = objectMapper.writeValueAsString(reportRequest.getSearchParams());
            }
        } catch (Exception ignored) {
            // Keep audit insert fault-isolated
        }

        ReportEmailLog emailLog = ReportEmailLog.builder()
                .id(logId)
                .tenantId(resolveTenantId(reportRequest != null ? reportRequest.getTenantId() : null))
                .moduleName(StringUtils.defaultString(moduleName))
                .reportName(reportDefinition != null
                        ? StringUtils.defaultIfBlank(reportDefinition.getReportName(),
                        reportRequest != null ? reportRequest.getReportName() : "")
                        : (reportRequest != null ? StringUtils.defaultString(reportRequest.getReportName()) : ""))
                .recipientEmail(recipientEmail)
                .userUuid(userInfo != null ? userInfo.getUuid() : null)
                .userName(userInfo != null ? userInfo.getName() : null)
                .userType(userInfo != null ? userInfo.getType() : null)
                .fromDate(span != null && span.fromDate != null ? span.fromDate.toString() : null)
                .toDate(span != null && span.toDate != null ? span.toDate.toString() : null)
                .status("QUEUED")
                .searchParamsJson(searchParamsJson)
                .createdTime(System.currentTimeMillis())
                .cacheKey(computeCacheKey(reportRequest, reportDefinition, moduleName))
                .build();

        auditRepository.saveQueuedLog(emailLog);
        return logId;
    }

    /**
     * Executes the report without pagination using the async query timeout, generates CSV bytes,
     * compresses to ZIP if above the configured threshold, and dispatches directly via Kafka.
     */
    @Async("reportAsyncExecutor")
    public void generateAndSendReportEmailAsync(ReportRequest reportRequest,
                                                ReportDefinition reportDefinition,
                                                String moduleName,
                                                String authToken,
                                                String recipientEmail) {
        processAndSendReportEmail(reportRequest, reportDefinition, moduleName, authToken, recipientEmail, null);
    }

    /**
     * Async execution variant tracking a previously persisted QUEUED audit log row.
     */
    @Async("reportAsyncExecutor")
    public void generateAndSendReportEmailAsync(ReportRequest reportRequest,
                                                ReportDefinition reportDefinition,
                                                String moduleName,
                                                String authToken,
                                                String recipientEmail,
                                                String auditLogId) {
        processAndSendReportEmail(reportRequest, reportDefinition, moduleName, authToken, recipientEmail, auditLogId);
    }

    private void processAndSendReportEmail(ReportRequest reportRequest,
                                           ReportDefinition reportDefinition,
                                           String moduleName,
                                           String authToken,
                                           String recipientEmail,
                                           String auditLogId) {
        if (!emailEnabled || !isSendMailRequested(reportRequest)) {
            updateAuditOutcome(auditLogId, "SKIPPED", null, null, null, Boolean.FALSE,
                    !emailEnabled ? "Report email feature is disabled" : "isEmail/sendMail not requested in payload",
                    null, null, null, null);
            return;
        }
        List<String> recipients;
        try {
            recipients = parseAndValidateRecipientList(recipientEmail);
        } catch (CustomException ex) {
            updateAuditOutcome(auditLogId, "SKIPPED", null, null, null, Boolean.FALSE, ex.getMessage(),
                    null, null, null, null);
            return;
        }

        Integer rowCount = null;
        String finalFileName = null;
        Long attachmentSizeBytes = null;
        Boolean compressed = Boolean.FALSE;
        String tenantId = resolveTenantId(reportRequest != null ? reportRequest.getTenantId() : null);
        String cacheKey = computeCacheKey(reportRequest, reportDefinition, moduleName);
        String fileStoreId = null;
        String fileStoreUrl = null;
        Long expiresAt = null;
        boolean useCsv = "csv".equalsIgnoreCase(StringUtils.trimToEmpty(exportFormat));

        try {
            byte[] exportBytes = null;
            String baseName = sanitizeFileName(reportDefinition.getReportName()) + "_" + System.currentTimeMillis();
            String rawFileName = baseName + (useCsv ? ".csv" : ".xlsx");
            String defaultMimeType = useCsv ? CSV_MIME_TYPE : XLSX_MIME_TYPE;

            // Phase 2: Try DB + filestore cache hit for .xlsx before executing report SQL
            if (!useCsv && filestoreEnabled && cacheKey != null && auditRepository != null) {
                CachedExport cached = auditRepository.findValidCachedExport(cacheKey, System.currentTimeMillis());
                if (cached != null && StringUtils.isNotBlank(cached.getFileStoreId())) {
                    String cachedTenant = StringUtils.defaultIfBlank(cached.getTenantId(), tenantId);
                    byte[] downloaded = downloadFromFilestore(cached.getFileStoreId(), cachedTenant);
                    if (downloaded != null && downloaded.length > 0) {
                        exportBytes = downloaded;
                        rowCount = cached.getRowCount() != null ? cached.getRowCount() : 0;
                        fileStoreId = cached.getFileStoreId();
                        fileStoreUrl = cached.getFileStoreUrl();
                        expiresAt = cached.getExpiresAt();
                        log.info("Cache HIT for report {} (cacheKey={}, fileStoreId={})",
                                reportDefinition.getReportName(), cacheKey, fileStoreId);
                    }
                }
            }

            if (exportBytes == null) {
                List<Map<String, Object>> maps = reportDataHelper.fetchAndDecryptRows(
                        reportRequest, reportDefinition, authToken, false, true);
                List<SourceColumn> columns = reportDefinition.getSourceColumns();
                List<List<Object>> rows = reportDataHelper.extractTabularRows(columns, maps);
                rowCount = rows.size();

                exportBytes = useCsv
                        ? buildCsvBytes(columns, rows)
                        : buildFastExcelBytes(columns, rows, reportDefinition, reportRequest, moduleName);

                if (!useCsv && filestoreEnabled && retentionDays > 0) {
                    long maxUploadBytes = filestoreMaxUploadMb > 0 ? filestoreMaxUploadMb * BYTES_PER_MB : Long.MAX_VALUE;
                    if (exportBytes.length <= maxUploadBytes) {
                        long computedExpiry = System.currentTimeMillis() + (retentionDays * MILLIS_PER_DAY);
                        FilestoreUploadResult uploaded = uploadToFilestore(
                                rawFileName, exportBytes, tenantId,
                                reportRequest != null ? reportRequest.getRequestInfo() : null,
                                computedExpiry);
                        if (uploaded != null && StringUtils.isNotBlank(uploaded.fileStoreId)) {
                            fileStoreId = uploaded.fileStoreId;
                            fileStoreUrl = uploaded.fileStoreUrl;
                            expiresAt = computedExpiry;
                        }
                    } else {
                        log.info("Skipping filestore upload for {} ({} bytes exceeds {} MB limit)",
                                rawFileName, exportBytes.length, filestoreMaxUploadMb);
                    }
                }
            }

            PreparedAttachment prepared = prepareAttachmentWithMeta(
                    rawFileName, baseName + ".zip", exportBytes, defaultMimeType);
            if (prepared.attachment == null) {
                updateAuditOutcome(auditLogId, "SKIPPED", rowCount, rawFileName,
                        prepared.payloadSizeBytes, prepared.compressed,
                        "Attachment size exceeded maxAttachmentMb limit",
                        cacheKey, fileStoreId, fileStoreUrl, expiresAt);
                return;
            }
            finalFileName = prepared.attachment.getFileName();
            attachmentSizeBytes = prepared.payloadSizeBytes;
            compressed = prepared.compressed;

            SendResult sendResult = sendEmailViaKafka(
                    reportRequest, reportDefinition, recipients, prepared.attachment, rowCount);
            updateAuditOutcome(auditLogId, sendResult.status, rowCount, finalFileName,
                    attachmentSizeBytes, compressed, sendResult.errorMessage,
                    cacheKey, fileStoreId, fileStoreUrl, expiresAt);
        } catch (Exception ex) {
            log.error("Async report email export failed for report: {}",
                    reportDefinition != null ? reportDefinition.getReportName() : "unknown", ex);
            updateAuditOutcome(auditLogId, "FAILED", rowCount, finalFileName,
                    attachmentSizeBytes, compressed, ex.getMessage(),
                    cacheKey, fileStoreId, fileStoreUrl, expiresAt);
        }
    }

    private void updateAuditOutcome(String auditLogId,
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
        if (auditRepository != null && StringUtils.isNotBlank(auditLogId)) {
            auditRepository.updateLogOutcome(auditLogId, status, rowCount, fileName,
                    attachmentSizeBytes, compressed, errorMessage,
                    cacheKey, fileStoreId, fileStoreUrl, expiresAt);
        }
    }

    /**
     * Compresses attachment bytes into a ZIP archive when size exceeds compressThresholdMb,
     * enforces maxAttachmentMb, and encodes the payload as Base64.
     */
    EmailAttachment prepareAttachment(String rawFileName, String zipFileName, byte[] rawBytes) throws IOException {
        return prepareAttachmentWithMeta(rawFileName, zipFileName, rawBytes, CSV_MIME_TYPE).attachment;
    }

    private PreparedAttachment prepareAttachmentWithMeta(String rawFileName,
                                                         String zipFileName,
                                                         byte[] rawBytes,
                                                         String defaultMimeType) throws IOException {
        byte[] payloadBytes = rawBytes;
        String fileName = rawFileName;
        String mimeType = defaultMimeType;
        boolean compressed = false;

        long compressThresholdBytes = compressThresholdMb > 0 ? compressThresholdMb * BYTES_PER_MB : Long.MAX_VALUE;
        if (rawBytes.length > compressThresholdBytes) {
            payloadBytes = compressToZip(rawFileName, rawBytes);
            fileName = zipFileName;
            mimeType = "application/zip";
            compressed = true;
            log.info("Compressed report {} from {} bytes to {} bytes ({})",
                    rawFileName, rawBytes.length, payloadBytes.length, zipFileName);
        }

        long maxAllowedBytes = maxAttachmentMb > 0 ? maxAttachmentMb * BYTES_PER_MB : Long.MAX_VALUE;
        if (payloadBytes.length > maxAllowedBytes) {
            log.error("Report attachment {} ({} bytes) exceeds max allowed attachment limit ({} bytes); skipping email send.",
                    fileName, payloadBytes.length, maxAllowedBytes);
            return new PreparedAttachment(null, (long) payloadBytes.length, compressed);
        }

        String base64 = Base64.getEncoder().encodeToString(payloadBytes);
        EmailAttachment attachment = EmailAttachment.builder()
                .fileName(fileName)
                .mimeType(mimeType)
                .base64Content(base64)
                .build();
        return new PreparedAttachment(attachment, (long) payloadBytes.length, compressed);
    }

    /**
     * Converts raw localization keys (e.g., reports.pt.receiptNo) or camelCase column names
     * into readable Title Case headings without making extra localization service calls.
     */
    String humanizeColumnLabel(String rawLabel, String fallbackName) {
        String candidate = StringUtils.isNotBlank(rawLabel) ? rawLabel.trim() : StringUtils.defaultString(fallbackName);
        if (candidate.contains(".")) {
            candidate = candidate.substring(candidate.lastIndexOf('.') + 1);
        }
        candidate = candidate.replace('_', ' ');
        candidate = candidate.replaceAll("([a-z0-9])([A-Z])", "$1 $2");
        String[] words = candidate.trim().split("\\s+");
        StringBuilder formatted = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (formatted.length() > 0) {
                formatted.append(' ');
            }
            formatted.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                formatted.append(word.substring(1));
            }
        }
        return formatted.toString();
    }

    byte[] compressToZip(String entryFileName, byte[] rawBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            ZipEntry entry = new ZipEntry(entryFileName);
            zos.putNextEntry(entry);
            zos.write(rawBytes);
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    /**
     * Builds RFC-4180 compliant UTF-8 CSV bytes with readable headers and plain numeric formatting.
     */
    byte[] buildCsvBytes(List<SourceColumn> columns, List<List<Object>> rows) {
        StringBuilder csv = new StringBuilder();
        if (columns != null && !columns.isEmpty()) {
            for (int i = 0; i < columns.size(); i++) {
                if (i > 0) {
                    csv.append(',');
                }
                SourceColumn col = columns.get(i);
                String header = humanizeColumnLabel(col.getLabel(), col.getName());
                csv.append(escapeCsvField(header));
            }
            csv.append("\r\n");
        }

        if (rows != null) {
            for (List<Object> row : rows) {
                if (row == null) {
                    continue;
                }
                for (int i = 0; i < row.size(); i++) {
                    if (i > 0) {
                        csv.append(',');
                    }
                    Object cell = row.get(i);
                    csv.append(escapeCsvField(formatCsvCellValue(cell)));
                }
                csv.append("\r\n");
            }
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Generates a styled, AWT-free XLSX workbook using fastexcel with readable headers,
     * frozen header row, auto-sized column widths, clean number formatting, and a Summary sheet.
     */
    byte[] buildFastExcelBytes(List<SourceColumn> columns,
                               List<List<Object>> rows,
                               ReportDefinition reportDefinition,
                               ReportRequest reportRequest,
                               String moduleName) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ZoneId zoneId = resolveZoneId();

        try (Workbook wb = new Workbook(baos, "mSeva Report Service", "1.0")) {
            wb.setGlobalDefaultFont("Calibri", 11);

            Worksheet dataSheet = wb.newWorksheet("Report Data");
            int colCount = columns != null ? columns.size() : 0;
            int totalRows = rows != null ? rows.size() : 0;

            if (colCount > 0) {
                int[] maxColChars = new int[colCount];
                dataSheet.freezePane(0, 1);
                dataSheet.rowHeight(0, 24);

                for (int c = 0; c < colCount; c++) {
                    SourceColumn col = columns.get(c);
                    String header = humanizeColumnLabel(col.getLabel(), col.getName());
                    dataSheet.value(0, c, header);
                    maxColChars[c] = header.length();
                }

                dataSheet.range(0, 0, 0, colCount - 1).style()
                        .bold()
                        .fontSize(11)
                        .fillColor("003366")
                        .fontColor("FFFFFF")
                        .horizontalAlignment("center")
                        .verticalAlignment("center")
                        .borderStyle(BorderStyle.THIN)
                        .borderColor("CBD5E1")
                        .set();

                if (rows != null) {
                    for (int rIdx = 0; rIdx < rows.size(); rIdx++) {
                        List<Object> row = rows.get(rIdx);
                        int excelRow = rIdx + 1;
                        boolean shadedRow = (rIdx % 2 == 1);
                        for (int c = 0; c < colCount; c++) {
                            SourceColumn col = columns.get(c);
                            Object cell = (row != null && c < row.size()) ? row.get(c) : null;
                            int displayWidth = writeExcelDataCell(
                                    dataSheet, excelRow, c, cell, col, shadedRow, zoneId);
                            if (displayWidth > maxColChars[c]) {
                                maxColChars[c] = displayWidth;
                            }
                        }
                    }
                }

                dataSheet.setAutoFilter(0, 0, totalRows, colCount - 1);
                for (int c = 0; c < colCount; c++) {
                    double width = Math.min(48.0, Math.max(14.0, maxColChars[c] + 4.0));
                    dataSheet.width(c, width);
                }
            } else {
                dataSheet.value(0, 0, "No data columns configured");
                dataSheet.width(0, 28);
            }

            writeSummaryWorksheet(wb, reportDefinition, reportRequest, moduleName, totalRows, zoneId);
            wb.finish();
        }
        return ensureContentTypesFirstInXlsx(baos.toByteArray());
    }

    /**
     * Reorders XLSX ZIP entries so [Content_Types].xml appears first.
     * Required for tika-core magic-byte detection (application/x-tika-ooxml) when uploading to egov-filestore.
     */
    byte[] ensureContentTypesFirstInXlsx(byte[] rawXlsxBytes) {
        if (rawXlsxBytes == null || rawXlsxBytes.length == 0) {
            return rawXlsxBytes;
        }
        Path tempZip = null;
        try {
            tempZip = Files.createTempFile("report-xlsx-", ".zip");
            Files.write(tempZip, rawXlsxBytes);
            try (ZipFile zipFile = new ZipFile(tempZip.toFile())) {
                ZipEntry contentTypesEntry = zipFile.getEntry("[Content_Types].xml");
                if (contentTypesEntry == null) {
                    return rawXlsxBytes;
                }
                ByteArrayOutputStream reordered = new ByteArrayOutputStream(rawXlsxBytes.length);
                byte[] buffer = new byte[8192];
                try (ZipOutputStream zos = new ZipOutputStream(reordered)) {
                    copyZipEntry(zipFile, contentTypesEntry, zos, buffer);
                    Enumeration<? extends ZipEntry> entries = zipFile.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        if (!"[Content_Types].xml".equals(entry.getName())) {
                            copyZipEntry(zipFile, entry, zos, buffer);
                        }
                    }
                }
                return reordered.toByteArray();
            }
        } catch (Exception ex) {
            log.debug("Could not reorder XLSX ZIP entries; using original bytes: {}", ex.getMessage());
            return rawXlsxBytes;
        } finally {
            if (tempZip != null) {
                try {
                    Files.deleteIfExists(tempZip);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup
                }
            }
        }
    }

    private void copyZipEntry(ZipFile zipFile, ZipEntry source, ZipOutputStream zos, byte[] buffer)
            throws IOException {
        zos.putNextEntry(new ZipEntry(source.getName()));
        try (InputStream in = zipFile.getInputStream(source)) {
            int bytesRead;
            while ((bytesRead = in.read(buffer)) > 0) {
                zos.write(buffer, 0, bytesRead);
            }
        }
        zos.closeEntry();
    }

    private int writeExcelDataCell(Worksheet ws,
                                   int rowIdx,
                                   int colIdx,
                                   Object cell,
                                   SourceColumn col,
                                   boolean shadedRow,
                                   ZoneId zoneId) {
        String numFormat = null;
        String align = "left";
        int displayLen = 0;

        if (cell == null) {
            ws.value(rowIdx, colIdx, (String) null);
        } else if (cell instanceof Number && col != null && col.getType() == TypeEnum.EPOCH) {
            String formattedEpoch = formatEpochForExcel(((Number) cell).longValue(), zoneId);
            ws.value(rowIdx, colIdx, formattedEpoch);
            displayLen = formattedEpoch.length();
        } else if (cell instanceof Number) {
            Number num = (Number) cell;
            double d = num.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                String text = String.valueOf(cell);
                ws.value(rowIdx, colIdx, text);
                displayLen = text.length();
            } else {
                ws.value(rowIdx, colIdx, num);
                boolean integral = isIntegralNumber(num);
                numFormat = integral ? "#,##0" : "#,##0.00";
                align = "right";
                displayLen = estimateFormattedNumberLength(num, integral);
            }
        } else if (cell instanceof Boolean) {
            ws.value(rowIdx, colIdx, (Boolean) cell);
            align = "center";
            displayLen = 5;
        } else if (cell instanceof Date) {
            String formattedDate = formatInstantForExcel(((Date) cell).toInstant(), zoneId);
            ws.value(rowIdx, colIdx, formattedDate);
            displayLen = formattedDate.length();
        } else if (cell instanceof LocalDate) {
            String formattedDate = ((LocalDate) cell).format(EXCEL_DATE_FORMATTER);
            ws.value(rowIdx, colIdx, formattedDate);
            displayLen = formattedDate.length();
        } else if (cell instanceof LocalDateTime) {
            String formattedDate = ((LocalDateTime) cell).format(EXCEL_DATETIME_FORMATTER);
            ws.value(rowIdx, colIdx, formattedDate);
            displayLen = formattedDate.length();
        } else if (cell instanceof ZonedDateTime) {
            String formattedDate = ((ZonedDateTime) cell).withZoneSameInstant(zoneId).format(EXCEL_DATETIME_FORMATTER);
            ws.value(rowIdx, colIdx, formattedDate);
            displayLen = formattedDate.length();
        } else {
            String text = String.valueOf(cell);
            ws.value(rowIdx, colIdx, text);
            displayLen = text.length();
        }

        org.dhatim.fastexcel.StyleSetter style = ws.style(rowIdx, colIdx);
        style.horizontalAlignment(align)
                .verticalAlignment("center")
                .borderStyle(BorderStyle.THIN)
                .borderColor("E2E8F0");
        if (shadedRow) {
            style.fillColor("F8FAFC");
        }
        if (numFormat != null) {
            style.format(numFormat);
        }
        style.set();
        return displayLen;
    }

    private void writeSummaryWorksheet(Workbook wb,
                                       ReportDefinition reportDefinition,
                                       ReportRequest reportRequest,
                                       String moduleName,
                                       int totalRows,
                                       ZoneId zoneId) {
        Worksheet summary = wb.newWorksheet("Summary");
        summary.width(0, 26);
        summary.width(1, 52);
        summary.rowHeight(0, 24);

        summary.value(0, 0, "mSeva Report Export Summary");
        summary.range(0, 0, 0, 1).style()
                .merge()
                .bold()
                .fontSize(12)
                .fillColor("003366")
                .fontColor("FFFFFF")
                .horizontalAlignment("left")
                .verticalAlignment("center")
                .set();

        RequestInfo requestInfo = reportRequest != null ? reportRequest.getRequestInfo() : null;
        String reportDisplayName = reportDefinition != null && StringUtils.isNotBlank(reportDefinition.getReportName())
                ? reportDefinition.getReportName()
                : (reportRequest != null ? StringUtils.defaultIfBlank(reportRequest.getReportName(), "N/A") : "N/A");
        String tenantDisplay = reportRequest != null && StringUtils.isNotBlank(reportRequest.getTenantId())
                ? reportRequest.getTenantId()
                : resolveTenantId(null);
        DateSpan span = reportRequest != null ? extractDateSpan(reportRequest.getSearchParams()) : null;
        String fromDateStr = (span != null && span.fromDate != null) ? span.fromDate.toString() : "N/A";
        String toDateStr = (span != null && span.toDate != null) ? span.toDate.toString() : "N/A";
        String generatedAt = ZonedDateTime.now(zoneId).format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss z"));

        writeSummaryRow(summary, 1, "Report Name", reportDisplayName);
        writeSummaryRow(summary, 2, "Module", StringUtils.defaultIfBlank(moduleName, "N/A"));
        writeSummaryRow(summary, 3, "Tenant ID", tenantDisplay);
        writeSummaryRow(summary, 4, "From Date", fromDateStr);
        writeSummaryRow(summary, 5, "To Date", toDateStr);

        summary.value(6, 0, "Total Records");
        summary.style(6, 0).bold().fillColor("F1F5F9").borderStyle(BorderStyle.THIN).borderColor("CBD5E1").set();
        summary.value(6, 1, totalRows);
        summary.style(6, 1).format("#,##0").horizontalAlignment("left")
                .borderStyle(BorderStyle.THIN).borderColor("CBD5E1").set();

        writeSummaryRow(summary, 7, "Export Format", "XLSX (Microsoft Excel)");
        writeSummaryRow(summary, 8, "Requested By", resolveSenderDisplay(requestInfo));
        writeSummaryRow(summary, 9, "Generated At", generatedAt);
    }

    private void writeSummaryRow(Worksheet summary, int rowIdx, String label, String value) {
        summary.value(rowIdx, 0, label);
        summary.style(rowIdx, 0)
                .bold()
                .fillColor("F1F5F9")
                .borderStyle(BorderStyle.THIN)
                .borderColor("CBD5E1")
                .set();
        summary.value(rowIdx, 1, StringUtils.defaultIfBlank(value, "N/A"));
        summary.style(rowIdx, 1)
                .borderStyle(BorderStyle.THIN)
                .borderColor("CBD5E1")
                .set();
    }

    private boolean isIntegralNumber(Number num) {
        return num instanceof Integer
                || num instanceof Long
                || num instanceof Short
                || num instanceof Byte
                || num instanceof BigInteger;
    }

    private int estimateFormattedNumberLength(Number num, boolean integral) {
        String raw = (num instanceof BigDecimal)
                ? ((BigDecimal) num).toPlainString()
                : String.valueOf(num);
        int len = raw.length();
        int extraCommas = Math.max(0, (len - 1) / 3);
        return len + extraCommas + (integral ? 0 : 3);
    }

    private String formatEpochForExcel(long rawEpoch, ZoneId zoneId) {
        long epochMillis = Math.abs(rawEpoch) < 100_000_000_000L ? rawEpoch * 1000L : rawEpoch;
        return formatInstantForExcel(Instant.ofEpochMilli(epochMillis), zoneId);
    }

    private String formatInstantForExcel(Instant instant, ZoneId zoneId) {
        ZonedDateTime zdt = instant.atZone(zoneId);
        boolean midnight = zdt.getHour() == 0 && zdt.getMinute() == 0 && zdt.getSecond() == 0;
        return zdt.format(midnight ? EXCEL_DATE_FORMATTER : EXCEL_DATETIME_FORMATTER);
    }

    private ZoneId resolveZoneId() {
        return TimeZone.getTimeZone(StringUtils.defaultIfBlank(timezone, "UTC")).toZoneId();
    }

    private String formatCsvCellValue(Object cell) {
        if (cell == null) {
            return "";
        }
        if (cell instanceof BigDecimal) {
            return ((BigDecimal) cell).toPlainString();
        }
        return String.valueOf(cell);
    }

    private String escapeCsvField(String value) {
        String safe = StringUtils.defaultString(value);
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private SendResult sendEmailViaKafka(ReportRequest reportRequest,
                                       ReportDefinition reportDefinition,
                                       List<String> recipients,
                                       EmailAttachment attachment,
                                       int rowCount) {
        if (!emailEnabled || !isSendMailRequested(reportRequest)
                || kafkaTemplate == null || recipients == null || recipients.isEmpty()) {
            return new SendResult("SKIPPED",
                    !emailEnabled ? "Report email feature is disabled"
                            : (!isSendMailRequested(reportRequest) ? "isEmail/sendMail not requested in payload"
                            : (kafkaTemplate == null ? "KafkaTemplate unavailable" : "Invalid recipient email")));
        }

        RequestInfo requestInfo = reportRequest.getRequestInfo();
        String tenantId = resolveTenantId(reportRequest.getTenantId());
        Map<String, String> localizedTemplates = fetchLocalizationTemplates(requestInfo, tenantId);

        String subjectTemplate = localizedTemplates.get(emailSubjectCode);
        String bodyTemplate = localizedTemplates.get(emailBodyCode);

        // Silent skip when localization templates are missing
        if (StringUtils.isBlank(subjectTemplate) || StringUtils.isBlank(bodyTemplate)) {
            return new SendResult("SKIPPED", "Localization template not configured");
        }

        User userInfo = requestInfo != null ? requestInfo.getUserInfo() : null;
        boolean isCitizen = isCitizenUser(userInfo);
        String userName = resolveRecipientDisplayName(requestInfo);
        String sentBy = resolveSenderDisplay(requestInfo);

        String portalUrl = resolvePortalUrl(isCitizen);
        DateSpan span = extractDateSpan(reportRequest.getSearchParams());
        String fromDateStr = (span != null && span.fromDate != null) ? span.fromDate.toString() : "";
        String toDateStr = (span != null && span.toDate != null) ? span.toDate.toString() : "";
        String reportDisplayName = StringUtils.defaultIfBlank(reportDefinition.getReportName(), reportRequest.getReportName());

        String subject = applyTemplatePlaceholders(subjectTemplate, userName, sentBy, reportDisplayName,
                fromDateStr, toDateStr, rowCount, portalUrl);
        String body = applyTemplatePlaceholders(bodyTemplate, userName, sentBy, reportDisplayName,
                fromDateStr, toDateStr, rowCount, portalUrl);

        List<EmailAttachment> inlineAttachments = null;
        if (body.contains("cid:" + LOGO_CONTENT_ID)) {
            EmailAttachment logoAttachment = loadLogoInlineAttachment();
            if (logoAttachment != null) {
                inlineAttachments = Collections.singletonList(logoAttachment);
            }
        }

        Email email = Email.builder()
                .emailTo(new LinkedHashSet<>(recipients))
                .subject(subject)
                .body(body)
                .isHTML(true)
                .inlineAttachments(inlineAttachments)
                .fileAttachments(Collections.singletonList(attachment))
                .build();

        EmailRequest emailRequest = EmailRequest.builder()
                .requestInfo(requestInfo)
                .email(email)
                .build();

        try {
            kafkaTemplate.send(emailNotificationTopic, emailRequest);
            return new SendResult("SENT", null);
        } catch (Exception ex) {
            log.error("Failed to publish report email request to Kafka topic {}: {}",
                    emailNotificationTopic, ex.getMessage());
            return new SendResult("FAILED", ex.getMessage());
        }
    }

    private String applyTemplatePlaceholders(String template,
                                             String userName,
                                             String sentBy,
                                             String reportName,
                                             String fromDate,
                                             String toDate,
                                             int rowCount,
                                             String portalUrl) {
        return StringUtils.defaultString(template)
                .replace("{userName}", StringUtils.defaultString(userName))
                .replace("{sentBy}", StringUtils.defaultString(sentBy))
                .replace("{reportName}", StringUtils.defaultString(reportName))
                .replace("{fromDate}", StringUtils.defaultString(fromDate))
                .replace("{toDate}", StringUtils.defaultString(toDate))
                .replace("{rowCount}", String.valueOf(rowCount))
                .replace("{maxInlineDays}", String.valueOf(maxInlineDays))
                .replace("{portalUrl}", StringUtils.defaultString(portalUrl));
    }

    private String resolveRecipientDisplayName(RequestInfo requestInfo) {
        User userInfo = requestInfo != null ? requestInfo.getUserInfo() : null;
        return (userInfo != null && StringUtils.isNotBlank(userInfo.getName()))
                ? userInfo.getName().trim()
                : "mSeva User";
    }

    private String resolveSenderDisplay(RequestInfo requestInfo) {
        User userInfo = requestInfo != null ? requestInfo.getUserInfo() : null;
        if (userInfo == null) {
            return "mSeva User";
        }
        String name = StringUtils.trimToNull(userInfo.getName());
        String username = StringUtils.trimToNull(userInfo.getUserName());
        if (name != null && username != null) {
            return name.equalsIgnoreCase(username) ? name : name + " (" + username + ")";
        }
        if (name != null) {
            return name;
        }
        return username != null ? username : "mSeva User";
    }

    private EmailAttachment loadLogoInlineAttachment() {
        if (StringUtils.isBlank(emailLogoUrl)) {
            return null;
        }
        return EmailAttachment.builder()
                .contentId(LOGO_CONTENT_ID)
                .mimeType("image/jpeg")
                .url(emailLogoUrl.trim())
                .build();
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> fetchLocalizationTemplates(RequestInfo requestInfo, String tenantId) {
        return fetchLocalizationCodes(requestInfo, tenantId, localizationModule,
                Arrays.asList(emailSubjectCode, emailBodyCode));
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> fetchLocalizationCodes(RequestInfo requestInfo,
                                                       String tenantId,
                                                       String module,
                                                       List<String> codesList) {
        Map<String, String> templates = new HashMap<>();
        if (codesList == null || codesList.isEmpty()) {
            return templates;
        }
        try {
            String locTenantId = resolveLocalizationTenantId(tenantId);
            String locale = resolveLocale(requestInfo);
            String codes = String.join(",", codesList);

            String baseLocHost = StringUtils.stripEnd(StringUtils.defaultString(localizationHost), "/");
            String uri = baseLocHost + localizationContextPath + localizationSearchEndpoint
                    + "?locale=" + locale
                    + "&tenantId=" + locTenantId
                    + "&module=" + module
                    + "&codes=" + codes;

            RequestInfoWrapper wrapper = new RequestInfoWrapper();
            wrapper.setRequestInfo(requestInfo != null ? requestInfo : new RequestInfo());

            String response = restTemplate.postForObject(uri, wrapper, String.class);
            if (StringUtils.isBlank(response)) {
                return templates;
            }
            List<Map<String, Object>> messages = JsonPath.read(response, "$.messages");
            if (messages != null) {
                for (Map<String, Object> msg : messages) {
                    Object codeObj = msg.get("code");
                    Object messageObj = msg.get("message");
                    if (codeObj != null && messageObj != null) {
                        templates.put(String.valueOf(codeObj), String.valueOf(messageObj));
                    }
                }
            }
        } catch (Exception ignored) {
            // Silently fall back when localization service or template is unavailable
        }
        return templates;
    }

    private String lookupEmailFromUserService(RequestInfo requestInfo, User userInfo, String tenantId) {
        if (StringUtils.isBlank(userHost)) {
            return null;
        }
        try {
            Map<String, Object> searchReq = new HashMap<>();
            searchReq.put("RequestInfo", requestInfo);
            searchReq.put("tenantId", resolveTenantId(StringUtils.defaultIfBlank(userInfo.getTenantId(), tenantId)));
            if (StringUtils.isNotBlank(userInfo.getUuid())) {
                searchReq.put("uuid", Collections.singletonList(userInfo.getUuid()));
            } else if (StringUtils.isNotBlank(userInfo.getUserName())) {
                searchReq.put("userName", userInfo.getUserName());
            } else {
                return null;
            }

            String baseUserHost = StringUtils.stripEnd(StringUtils.defaultString(userHost), "/");
            String url = baseUserHost + userSearchEndpoint;
            String response = restTemplate.postForObject(url, searchReq, String.class);
            if (StringUtils.isBlank(response)) {
                return null;
            }
            Object emailObj = JsonPath.read(response, "$.user[0].emailId");
            return emailObj != null ? String.valueOf(emailObj) : null;
        } catch (Exception ex) {
            log.debug("Could not fetch user email from user service: {}", ex.getMessage());
            return null;
        }
    }

    public boolean hasValidEmail(String email) {
        if (StringUtils.isBlank(email) || UNSAFE_EMAIL_CHARS_PATTERN.matcher(email).find()) {
            return false;
        }
        String trimmed = email.trim();
        if (trimmed.length() > 254 || trimmed.contains("..")) {
            return false;
        }
        int atIdx = trimmed.indexOf('@');
        if (atIdx <= 0 || atIdx > 64 || trimmed.indexOf('@', atIdx + 1) >= 0) {
            return false;
        }
        return EMAIL_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Builds a deterministic SHA-256 cache key across tenantId, module, reportName, format, and all non-transport
     * search parameters. Returns null when shared caching should be bypassed (disabled, forceRefresh, user-scoped SQL,
     * or date range includes today).
     */
    String computeCacheKey(ReportRequest reportRequest, ReportDefinition reportDefinition, String moduleName) {
        if (!cacheEnabled || retentionDays <= 0 || reportRequest == null || reportDefinition == null) {
            return null;
        }
        if (Boolean.TRUE.equals(reportRequest.getForceRefresh())) {
            return null;
        }
        String query = reportDefinition.getQuery();
        if (query != null) {
            String lowerQuery = query.toLowerCase(Locale.ROOT);
            if (lowerQuery.contains("$userid") || lowerQuery.contains(":userid")) {
                return null;
            }
        }
        if (skipCacheIfIncludesToday && !CollectionUtils.isEmpty(reportRequest.getSearchParams())) {
            DateSpan span = extractDateSpan(reportRequest.getSearchParams());
            if (span != null && span.toDate != null && !span.toDate.isBefore(LocalDate.now(resolveZoneId()))) {
                return null;
            }
        }

        List<String> canonicalParams = new ArrayList<>();
        if (reportRequest.getSearchParams() != null) {
            for (SearchParam p : reportRequest.getSearchParams()) {
                if (p == null || StringUtils.isBlank(p.getName())) {
                    continue;
                }
                String lowerName = p.getName().trim().toLowerCase(Locale.ROOT);
                if (NON_CACHE_KEY_PARAM_NAMES.contains(lowerName)) {
                    continue;
                }
                canonicalParams.add(lowerName + "=" + serializeParamInput(p.getInput()));
            }
        }
        Collections.sort(canonicalParams);

        String tenantId = resolveTenantId(reportRequest.getTenantId());
        String reportName = StringUtils.defaultIfBlank(reportDefinition.getReportName(), reportRequest.getReportName());
        String format = StringUtils.defaultIfBlank(exportFormat, "xlsx").trim().toLowerCase(Locale.ROOT);

        String rawKey = tenantId + "|" + StringUtils.defaultString(moduleName) + "|"
                + StringUtils.defaultString(reportName) + "|" + format + "|"
                + String.join("&", canonicalParams);
        return sha256Hex(rawKey);
    }

    private String serializeParamInput(Object input) {
        if (input == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(input);
        } catch (Exception ex) {
            return String.valueOf(input);
        }
    }

    private String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception ex) {
            return Integer.toHexString(text.hashCode());
        }
    }

    FilestoreUploadResult uploadToFilestore(String fileName,
                                            byte[] xlsxBytes,
                                            String tenantId,
                                            RequestInfo requestInfo,
                                            long expiresAt) {
        if (StringUtils.isBlank(filestoreHost) || xlsxBytes == null || xlsxBytes.length == 0) {
            return null;
        }
        try {
            String baseHost = StringUtils.stripEnd(filestoreHost, "/");
            String uploadUrl = baseHost + filestoreUploadEndpoint;

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            HttpHeaders fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(MediaType.parseMediaType(FILESTORE_XLSX_MIME_TYPE));
            ByteArrayResource resource = new ByteArrayResource(xlsxBytes) {
                @Override
                public String getFilename() {
                    return fileName;
                }
            };
            body.add("file", new HttpEntity<>(resource, fileHeaders));
            body.add("tenantId", tenantId);
            body.add("module", StringUtils.defaultIfBlank(filestoreModule, "report-exports"));
            body.add("expiryDate", String.valueOf(expiresAt));
            if (requestInfo != null) {
                body.add("requestInfo", objectMapper.writeValueAsString(requestInfo));
            }

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            String response = restTemplate.postForObject(uploadUrl, new HttpEntity<>(body, headers), String.class);
            if (StringUtils.isBlank(response)) {
                return null;
            }
            String fileStoreId = JsonPath.read(response, "$.files[0].fileStoreId");
            if (StringUtils.isBlank(fileStoreId)) {
                return null;
            }
            String resolvedUrl = fetchFilestoreUrl(baseHost, tenantId, fileStoreId);
            return new FilestoreUploadResult(fileStoreId, resolvedUrl);
        } catch (Exception ex) {
            log.warn("Failed to upload report {} to egov-filestore (email delivery will continue): {}",
                    fileName, ex.getMessage());
            return null;
        }
    }

    private String fetchFilestoreUrl(String baseHost, String tenantId, String fileStoreId) {
        try {
            String lookupUrl = baseHost + filestoreUrlEndpoint
                    + "?tenantId=" + tenantId
                    + "&fileStoreIds=" + fileStoreId;
            String response = restTemplate.getForObject(lookupUrl, String.class);
            if (StringUtils.isNotBlank(response)) {
                Object directUrl = JsonPath.read(response, "$['" + fileStoreId + "']");
                if (directUrl != null && StringUtils.isNotBlank(String.valueOf(directUrl))) {
                    return String.valueOf(directUrl);
                }
            }
        } catch (Exception ex) {
            log.debug("Could not fetch filestore download URL for {}: {}", fileStoreId, ex.getMessage());
        }
        return baseHost + filestoreDownloadEndpoint + "?fileStoreId=" + fileStoreId + "&tenantId=" + tenantId;
    }

    byte[] downloadFromFilestore(String fileStoreId, String tenantId) {
        if (StringUtils.isBlank(filestoreHost) || StringUtils.isBlank(fileStoreId)) {
            return null;
        }
        try {
            String baseHost = StringUtils.stripEnd(filestoreHost, "/");
            String url = baseHost + filestoreDownloadEndpoint
                    + "?fileStoreId=" + fileStoreId
                    + "&tenantId=" + resolveTenantId(tenantId);
            return restTemplate.getForObject(url, byte[].class);
        } catch (Exception ex) {
            log.warn("Cached filestore download failed for fileStoreId={} (falling back to SQL): {}",
                    fileStoreId, ex.getMessage());
            return null;
        }
    }

    static final class FilestoreUploadResult {
        private final String fileStoreId;
        private final String fileStoreUrl;

        FilestoreUploadResult(String fileStoreId, String fileStoreUrl) {
            this.fileStoreId = fileStoreId;
            this.fileStoreUrl = fileStoreUrl;
        }
    }

    private boolean isCitizenUser(User userInfo) {
        if (userInfo == null) {
            return false;
        }
        if (CITIZEN_TYPE.equalsIgnoreCase(userInfo.getType())) {
            return true;
        }
        if (userInfo.getRoles() != null) {
            for (Role role : userInfo.getRoles()) {
                if (role != null && CITIZEN_TYPE.equalsIgnoreCase(role.getCode())) {
                    return true;
                }
            }
        }
        return false;
    }

    private String resolvePortalUrl(boolean isCitizen) {
        String base = StringUtils.defaultString(uiAppHost);
        if (!base.isEmpty() && !base.endsWith("/")) {
            base = base + "/";
        }
        return base + (isCitizen ? StringUtils.defaultString(citizenLoginPath) : StringUtils.defaultString(employeeLoginPath));
    }

    private String resolveLocalizationTenantId(String tenantId) {
        String safeTenant = resolveTenantId(tenantId);
        if (localizationStateLevel && safeTenant.contains(".")) {
            String[] parts = safeTenant.split("\\.");
            if (parts.length > 0 && StringUtils.isNotBlank(parts[0])) {
                return parts[0];
            }
        }
        return safeTenant;
    }

    private String resolveLocale(RequestInfo requestInfo) {
        if (requestInfo != null && StringUtils.isNotBlank(requestInfo.getMsgId())) {
            String[] parts = requestInfo.getMsgId().split("\\|");
            if (parts.length >= 2 && StringUtils.isNotBlank(parts[1])) {
                return parts[1].trim();
            }
        }
        return DEFAULT_LOCALE;
    }

    private String resolveTenantId(String tenantId) {
        return StringUtils.isNotBlank(tenantId) ? tenantId : stateLevelTenantId;
    }

    private String sanitizeFileName(String name) {
        String safe = StringUtils.defaultIfBlank(name, "report");
        return safe.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private DateSpan extractDateSpan(List<SearchParam> searchParams) {
        LocalDate fromDate = null;
        LocalDate toDate = null;

        for (SearchParam param : searchParams) {
            if (param == null || param.getName() == null || param.getInput() == null) {
                continue;
            }
            String lowerName = param.getName().trim().toLowerCase(Locale.ROOT);
            if (FROM_DATE_PARAM_NAMES.contains(lowerName)) {
                fromDate = parseToLocalDate(param.getInput());
            } else if (TO_DATE_PARAM_NAMES.contains(lowerName)) {
                toDate = parseToLocalDate(param.getInput());
            }
        }
        if (fromDate == null || toDate == null) {
            return null;
        }
        return new DateSpan(fromDate, toDate);
    }

    /**
     * Parses epoch milliseconds/seconds or common date strings into LocalDate in the configured timezone.
     */
    LocalDate parseToLocalDate(Object input) {
        if (input == null) {
            return null;
        }
        ZoneId zoneId = TimeZone.getTimeZone(StringUtils.defaultIfBlank(timezone, "UTC")).toZoneId();
        if (input instanceof Number) {
            return epochToLocalDate(((Number) input).longValue(), zoneId);
        }
        String text = String.valueOf(input).trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.matches("^-?\\d+$")) {
            return epochToLocalDate(Long.parseLong(text), zoneId);
        }
        for (DateTimeFormatter formatter : SUPPORTED_DATE_FORMATTERS) {
            try {
                return LocalDate.parse(text, formatter);
            } catch (DateTimeParseException ignored) {
                // Try next supported format
            }
        }
        try {
            return OffsetDateTime.parse(text).atZoneSameInstant(zoneId).toLocalDate();
        } catch (DateTimeParseException ignored) {
            log.debug("Unable to parse date parameter value '{}' for range check", text);
            return null;
        }
    }

    private LocalDate epochToLocalDate(long rawEpoch, ZoneId zoneId) {
        long epochMillis = Math.abs(rawEpoch) < 100_000_000_000L ? rawEpoch * 1000L : rawEpoch;
        return Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate();
    }

    private static final class DateSpan {
        private final LocalDate fromDate;
        private final LocalDate toDate;

        private DateSpan(LocalDate fromDate, LocalDate toDate) {
            this.fromDate = fromDate;
            this.toDate = toDate;
        }
    }

    private static final class PreparedAttachment {
        private final EmailAttachment attachment;
        private final Long payloadSizeBytes;
        private final Boolean compressed;

        private PreparedAttachment(EmailAttachment attachment, Long payloadSizeBytes, Boolean compressed) {
            this.attachment = attachment;
            this.payloadSizeBytes = payloadSizeBytes;
            this.compressed = compressed;
        }
    }

    private static final class SendResult {
        private final String status;
        private final String errorMessage;

        private SendResult(String status, String errorMessage) {
            this.status = status;
            this.errorMessage = errorMessage;
        }
    }
}
