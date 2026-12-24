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
import org.egov.swagger.model.ColumnDetail.TypeEnum;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.ReportRequest;
import org.egov.swagger.model.SearchParam;
import org.egov.swagger.model.SourceColumn;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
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
    private static final String CSV_MIME_TYPE = "text/csv";
    private static final String XLSX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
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
     * Returns true when email export is enabled in application properties, sendMail is true in request,
     * both fromDate and toDate exist in searchParams, and their span exceeds maxInlineDays.
     */
    public boolean isDateRangeExceedingMaxDays(ReportRequest reportRequest) {
        if (!emailEnabled || !isSendMailRequested(reportRequest)
                || reportRequest == null || CollectionUtils.isEmpty(reportRequest.getSearchParams())) {
            return false;
        }
        DateSpan span = extractDateSpan(reportRequest.getSearchParams());
        if (span == null || span.fromDate == null || span.toDate == null) {
            return false;
        }
        long daysBetween = ChronoUnit.DAYS.between(span.fromDate, span.toDate);
        return daysBetween > maxInlineDays;
    }

    /**
     * Checks whether the caller explicitly requested email delivery via ReportRequest.sendMail
     * or a searchParam named sendMail / sendmail / sendEmail / send_mail.
     */
    public boolean isSendMailRequested(ReportRequest reportRequest) {
        if (reportRequest == null) {
            return false;
        }
        if (reportRequest.getSendMail() != null) {
            return Boolean.TRUE.equals(reportRequest.getSendMail());
        }
        if (reportRequest.getSearchParams() != null) {
            for (SearchParam param : reportRequest.getSearchParams()) {
                if (param != null && param.getName() != null && param.getInput() != null) {
                    String name = param.getName().trim();
                    if ("sendmail".equalsIgnoreCase(name)
                            || "send_mail".equalsIgnoreCase(name)
                            || "sendemail".equalsIgnoreCase(name)
                            || "send_email".equalsIgnoreCase(name)) {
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
     * Resolves recipient email with priority:
     * 1) ReportRequest payload emailId (top-level or searchParams),
     * 2) RequestInfo.userInfo.emailId,
     * 3) egov-user /user/_search fallback.
     */
    public String resolveAndValidateRecipientEmail(ReportRequest reportRequest) {
        if (reportRequest != null) {
            String payloadEmail = extractPayloadEmail(reportRequest);
            if (StringUtils.isNotBlank(payloadEmail)) {
                String trimmed = payloadEmail.trim();
                if (!hasValidEmail(trimmed)) {
                    throw new CustomException("INVALID_EMAIL_ID",
                            "Invalid recipient email ID provided in report request: " + trimmed);
                }
                return trimmed;
            }
            return resolveAndValidateRecipientEmail(reportRequest.getRequestInfo(), reportRequest.getTenantId());
        }
        return resolveAndValidateRecipientEmail(null, null);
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
                    !emailEnabled ? "Report email feature is disabled" : "sendMail not requested in payload");
            return;
        }
        if (!hasValidEmail(recipientEmail)) {
            updateAuditOutcome(auditLogId, "SKIPPED", null, null, null, Boolean.FALSE, "Invalid recipient email");
            return;
        }
        Integer rowCount = null;
        String finalFileName = null;
        Long attachmentSizeBytes = null;
        Boolean compressed = Boolean.FALSE;
        try {
            List<Map<String, Object>> maps = reportDataHelper.fetchAndDecryptRows(
                    reportRequest, reportDefinition, authToken, false, true);
            List<SourceColumn> columns = reportDefinition.getSourceColumns();
            List<List<Object>> rows = reportDataHelper.extractTabularRows(columns, maps);
            rowCount = rows.size();

            boolean useCsv = "csv".equalsIgnoreCase(StringUtils.trimToEmpty(exportFormat));
            byte[] exportBytes = useCsv
                    ? buildCsvBytes(columns, rows)
                    : buildFastExcelBytes(columns, rows, reportDefinition, reportRequest, moduleName);
            String baseName = sanitizeFileName(reportDefinition.getReportName()) + "_" + System.currentTimeMillis();
            String rawFileName = baseName + (useCsv ? ".csv" : ".xlsx");
            String defaultMimeType = useCsv ? CSV_MIME_TYPE : XLSX_MIME_TYPE;

            PreparedAttachment prepared = prepareAttachmentWithMeta(
                    rawFileName, baseName + ".zip", exportBytes, defaultMimeType);
            if (prepared.attachment == null) {
                updateAuditOutcome(auditLogId, "SKIPPED", rowCount, rawFileName,
                        prepared.payloadSizeBytes, prepared.compressed,
                        "Attachment size exceeded maxAttachmentMb limit");
                return;
            }
            finalFileName = prepared.attachment.getFileName();
            attachmentSizeBytes = prepared.payloadSizeBytes;
            compressed = prepared.compressed;

            SendResult sendResult = sendEmailViaKafka(
                    reportRequest, reportDefinition, recipientEmail, prepared.attachment, rowCount);
            updateAuditOutcome(auditLogId, sendResult.status, rowCount, finalFileName,
                    attachmentSizeBytes, compressed, sendResult.errorMessage);
        } catch (Exception ex) {
            log.error("Async report email export failed for report: {}",
                    reportDefinition != null ? reportDefinition.getReportName() : "unknown", ex);
            updateAuditOutcome(auditLogId, "FAILED", rowCount, finalFileName,
                    attachmentSizeBytes, compressed, ex.getMessage());
        }
    }

    private void updateAuditOutcome(String auditLogId,
                                    String status,
                                    Integer rowCount,
                                    String fileName,
                                    Long attachmentSizeBytes,
                                    Boolean compressed,
                                    String errorMessage) {
        if (auditRepository != null && StringUtils.isNotBlank(auditLogId)) {
            auditRepository.updateLogOutcome(auditLogId, status, rowCount, fileName,
                    attachmentSizeBytes, compressed, errorMessage);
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
        return baos.toByteArray();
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
        writeSummaryRow(summary, 8, "Requested By", resolveRecipientDisplayName(requestInfo));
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
                                       String recipientEmail,
                                       EmailAttachment attachment,
                                       int rowCount) {
        if (!emailEnabled || !isSendMailRequested(reportRequest)
                || kafkaTemplate == null || !hasValidEmail(recipientEmail)) {
            return new SendResult("SKIPPED",
                    !emailEnabled ? "Report email feature is disabled"
                            : (!isSendMailRequested(reportRequest) ? "sendMail not requested in payload"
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

        String portalUrl = resolvePortalUrl(isCitizen);
        DateSpan span = extractDateSpan(reportRequest.getSearchParams());
        String fromDateStr = (span != null && span.fromDate != null) ? span.fromDate.toString() : "";
        String toDateStr = (span != null && span.toDate != null) ? span.toDate.toString() : "";
        String reportDisplayName = StringUtils.defaultIfBlank(reportDefinition.getReportName(), reportRequest.getReportName());

        String subject = applyTemplatePlaceholders(subjectTemplate, userName, reportDisplayName,
                fromDateStr, toDateStr, rowCount, portalUrl);
        String body = applyTemplatePlaceholders(bodyTemplate, userName, reportDisplayName,
                fromDateStr, toDateStr, rowCount, portalUrl);

        List<EmailAttachment> inlineAttachments = null;
        if (body.contains("cid:" + LOGO_CONTENT_ID)) {
            EmailAttachment logoAttachment = loadLogoInlineAttachment();
            if (logoAttachment != null) {
                inlineAttachments = Collections.singletonList(logoAttachment);
            }
        }

        Email email = Email.builder()
                .emailTo(Collections.singleton(recipientEmail))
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
                                             String reportName,
                                             String fromDate,
                                             String toDate,
                                             int rowCount,
                                             String portalUrl) {
        return StringUtils.defaultString(template)
                .replace("{userName}", StringUtils.defaultString(userName))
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
        return StringUtils.isNotBlank(email) && EMAIL_PATTERN.matcher(email.trim()).matches();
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
