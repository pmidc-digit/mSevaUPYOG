package org.egov.report.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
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
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ReportEmailServiceTest {

    private ReportDataHelper reportDataHelper;
    private RestTemplate restTemplate;
    private KafkaTemplate<String, Object> kafkaTemplate;
    private ReportEmailAuditRepository auditRepository;
    private ReportEmailService reportEmailService;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() {
        reportDataHelper = mock(ReportDataHelper.class);
        restTemplate = mock(RestTemplate.class);
        kafkaTemplate = mock(KafkaTemplate.class);
        auditRepository = mock(ReportEmailAuditRepository.class);

        reportEmailService = new ReportEmailService(
                reportDataHelper, restTemplate, kafkaTemplate, auditRepository, new ObjectMapper());
        ReflectionTestUtils.setField(reportEmailService, "maxInlineDays", 15L);
        ReflectionTestUtils.setField(reportEmailService, "maxExportDays", 180L);
        ReflectionTestUtils.setField(reportEmailService, "emailEnabled", true);
        ReflectionTestUtils.setField(reportEmailService, "compressThresholdMb", 5L);
        ReflectionTestUtils.setField(reportEmailService, "maxAttachmentMb", 15L);
        ReflectionTestUtils.setField(reportEmailService, "timezone", "UTC");
        ReflectionTestUtils.setField(reportEmailService, "emailNotificationTopic", "org.egov.core.notification.email");
        ReflectionTestUtils.setField(reportEmailService, "localizationHost", "http://localhost:8095");
        ReflectionTestUtils.setField(reportEmailService, "localizationContextPath", "/localization/messages/v1");
        ReflectionTestUtils.setField(reportEmailService, "localizationSearchEndpoint", "/_search");
        ReflectionTestUtils.setField(reportEmailService, "localizationStateLevel", true);
        ReflectionTestUtils.setField(reportEmailService, "localizationModule", "rainmaker-report");
        ReflectionTestUtils.setField(reportEmailService, "emailSubjectCode", "REPORT_DATA_EMAIL_SUBJECT");
        ReflectionTestUtils.setField(reportEmailService, "emailBodyCode", "REPORT_DATA_EMAIL_BODY");
        ReflectionTestUtils.setField(reportEmailService, "uiAppHost", "https://mseva.lgpunjab.gov.in/");
        ReflectionTestUtils.setField(reportEmailService, "citizenLoginPath", "citizen/user/login");
        ReflectionTestUtils.setField(reportEmailService, "employeeLoginPath", "employee/user/login");
        ReflectionTestUtils.setField(reportEmailService, "stateLevelTenantId", "pb");
    }

    private ReportRequest requestWithDates(Object fromVal, Object toVal) {
        ReportRequest req = new ReportRequest();
        req.setTenantId("pb.amritsar");
        req.setReportName("DailyCollection");
        RequestInfo ri = new RequestInfo();
        ri.setMsgId("msg|en_IN");
        ri.setUserInfo(User.builder().id(1L).uuid("u-1").name("Asha").type("EMPLOYEE").emailId("asha@punjab.gov.in").build());
        req.setRequestInfo(ri);

        SearchParam from = new SearchParam();
        from.setName("fromDate");
        from.setInput(fromVal);

        SearchParam to = new SearchParam();
        to.setName("toDate");
        to.setInput(toVal);

        req.setSearchParams(Arrays.asList(from, to));
        return req;
    }

    @Test
    public void testDateRangeDetectionBoundary() {
        assertFalse(reportEmailService.isDateRangeExceedingMaxDays(
                requestWithDates("2026-01-01", "2026-01-16")));

        assertTrue(reportEmailService.isDateRangeExceedingMaxDays(
                requestWithDates("2026-01-01", "2026-01-17")));

        assertTrue(reportEmailService.isDateRangeExceedingMaxDays(
                requestWithDates(1767225600000L, 1768953599000L)));
    }

    @Test(expected = CustomException.class)
    public void testValidateExportDateRangeRejectsExceedingMaxExportDays() {
        reportEmailService.validateExportDateRange(requestWithDates("2026-01-01", "2026-09-01"));
    }

    @Test
    public void testBuildCsvBytesEscapesSpecialChars() {
        SourceColumn c1 = new SourceColumn();
        c1.setName("name");
        c1.setLabel("Citizen, Name");
        SourceColumn c2 = new SourceColumn();
        c2.setName("remarks");
        c2.setLabel("Remarks");

        byte[] bytes = reportEmailService.buildCsvBytes(
                Arrays.asList(c1, c2),
                Collections.singletonList(Arrays.asList("Doe, \"John\"", null)));

        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertEquals("\"Citizen, Name\",Remarks\r\n\"Doe, \"\"John\"\"\",\r\n", csv);
    }

    @Test
    public void testPrepareAttachmentCompressesAboveThreshold() throws Exception {
        ReflectionTestUtils.setField(reportEmailService, "compressThresholdMb", 1L);
        byte[] largeCsv = new byte[1200 * 1024]; // ~1.2 MB repetitive zeros -> compresses to a few KB
        Arrays.fill(largeCsv, (byte) 'A');

        EmailAttachment attachment = reportEmailService.prepareAttachment("Daily.csv", "Daily.zip", largeCsv);

        assertNotNull(attachment);
        assertEquals("Daily.zip", attachment.getFileName());
        assertEquals("application/zip", attachment.getMimeType());

        byte[] zipBytes = Base64.getDecoder().decode(attachment.getBase64Content());
        assertTrue(zipBytes.length < largeCsv.length);
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry = zis.getNextEntry();
            assertNotNull(entry);
            assertEquals("Daily.csv", entry.getName());
        }
    }

    @Test
    public void testPrepareAttachmentReturnsNullWhenExceedingMaxAttachmentLimit() throws Exception {
        ReflectionTestUtils.setField(reportEmailService, "compressThresholdMb", 50L);
        ReflectionTestUtils.setField(reportEmailService, "maxAttachmentMb", 1L);
        byte[] oversized = new byte[1100 * 1024];

        EmailAttachment attachment = reportEmailService.prepareAttachment("Big.csv", "Big.zip", oversized);

        assertNull(attachment);
    }

    @Test
    public void testAsyncEmailPublishesKafkaMessageWithDirectBase64Csv() {
        ReportRequest req = requestWithDates("2026-01-01", "2026-01-20");

        ReportDefinition def = new ReportDefinition();
        def.setReportName("DailyCollection");
        SourceColumn c1 = new SourceColumn();
        c1.setName("receipt");
        c1.setLabel("Receipt");
        c1.setType(TypeEnum.STRING);
        def.setSourceColumns(Collections.singletonList(c1));

        Map<String, Object> rowMap = new HashMap<>();
        rowMap.put("receipt", "REC-99");
        List<Map<String, Object>> maps = Collections.singletonList(rowMap);
        when(reportDataHelper.fetchAndDecryptRows(req, def, "auth-1", false, true)).thenReturn(maps);
        when(reportDataHelper.extractTabularRows(def.getSourceColumns(), maps))
                .thenReturn(Collections.singletonList(Collections.singletonList("REC-99")));

        String locJson = "{\"messages\":["
                + "{\"code\":\"REPORT_DATA_EMAIL_SUBJECT\",\"message\":\"Report {reportName} ({fromDate} to {toDate})\"},"
                + "{\"code\":\"REPORT_DATA_EMAIL_BODY\",\"message\":\"Hello {userName}, {rowCount} rows attached. Login: {portalUrl}\"}"
                + "]}";
        when(restTemplate.postForObject(contains("/localization/messages/v1/_search"), any(), eq(String.class)))
                .thenReturn(locJson);

        String logId = reportEmailService.recordQueuedEmailLog(req, def, "PT", "asha@punjab.gov.in");
        verify(auditRepository).saveQueuedLog(any(ReportEmailLog.class));

        reportEmailService.generateAndSendReportEmailAsync(req, def, "PT", "auth-1", "asha@punjab.gov.in", logId);

        ArgumentCaptor<EmailRequest> captor = ArgumentCaptor.forClass(EmailRequest.class);
        verify(kafkaTemplate).send(eq("org.egov.core.notification.email"), captor.capture());
        verify(auditRepository).updateLogOutcome(
                eq(logId), eq("SENT"), eq(1), endsWith(".csv"), anyLong(), eq(Boolean.FALSE), isNull());

        EmailRequest sent = captor.getValue();
        assertEquals(Collections.singleton("asha@punjab.gov.in"), sent.getEmail().getEmailTo());
        assertEquals("Report DailyCollection (2026-01-01 to 2026-01-20)", sent.getEmail().getSubject());
        assertEquals("Hello Asha, 1 rows attached. Login: https://mseva.lgpunjab.gov.in/employee/user/login",
                sent.getEmail().getBody());
        assertNull(sent.getEmail().getAttachments());
        assertEquals(1, sent.getEmail().getFileAttachments().size());

        EmailAttachment att = sent.getEmail().getFileAttachments().get(0);
        assertEquals("text/csv", att.getMimeType());
        assertTrue(att.getFileName().endsWith(".csv"));
        String decodedCsv = new String(Base64.getDecoder().decode(att.getBase64Content()), StandardCharsets.UTF_8);
        assertEquals("Receipt\r\nREC-99\r\n", decodedCsv);
    }

    @Test
    public void testAsyncEmailSkipsSilentlyWhenLocalizationTemplateMissing() {
        ReportRequest req = requestWithDates("2026-01-01", "2026-01-20");
        ReportDefinition def = new ReportDefinition();
        def.setReportName("DailyCollection");
        SourceColumn c1 = new SourceColumn();
        c1.setName("receipt");
        c1.setLabel("Receipt");
        c1.setType(TypeEnum.STRING);
        def.setSourceColumns(Collections.singletonList(c1));

        when(reportDataHelper.fetchAndDecryptRows(req, def, "auth-1", false, true)).thenReturn(Collections.emptyList());
        when(reportDataHelper.extractTabularRows(any(), any())).thenReturn(Collections.emptyList());
        when(restTemplate.postForObject(contains("/localization/messages/v1/_search"), any(), eq(String.class)))
                .thenReturn("{\"messages\":[]}");

        reportEmailService.generateAndSendReportEmailAsync(req, def, "PT", "auth-1", "asha@punjab.gov.in", "log-skip-1");

        verify(kafkaTemplate, never()).send(anyString(), any());
        verify(auditRepository).updateLogOutcome(
                eq("log-skip-1"), eq("SKIPPED"), eq(0), endsWith(".csv"), anyLong(), eq(Boolean.FALSE), anyString());
    }

    @Test
    public void testPayloadEmailTakesPriorityOverUserInfoEmail() {
        ReportRequest req = requestWithDates("2026-01-01", "2026-01-20");
        req.setEmailId("custom.report@punjab.gov.in");

        String resolved = reportEmailService.resolveAndValidateRecipientEmail(req);
        assertEquals("custom.report@punjab.gov.in", resolved);
    }

    @Test
    public void testSearchParamEmailTakesPriorityOverUserInfoEmail() {
        ReportRequest req = requestWithDates("2026-01-01", "2026-01-20");
        SearchParam emailParam = new SearchParam();
        emailParam.setName("email");
        emailParam.setInput("param.report@punjab.gov.in");
        req.setSearchParams(Arrays.asList(req.getSearchParams().get(0), req.getSearchParams().get(1), emailParam));

        String resolved = reportEmailService.resolveAndValidateRecipientEmail(req);
        assertEquals("param.report@punjab.gov.in", resolved);
    }

    @Test
    public void testFallsBackToUserInfoEmailWhenPayloadEmailAbsent() {
        ReportRequest req = requestWithDates("2026-01-01", "2026-01-20");

        String resolved = reportEmailService.resolveAndValidateRecipientEmail(req);
        assertEquals("asha@punjab.gov.in", resolved);
    }

    @Test(expected = CustomException.class)
    public void testRejectsInvalidPayloadEmail() {
        ReportRequest req = requestWithDates("2026-01-01", "2026-01-20");
        req.setEmailId("not-an-email");

        reportEmailService.resolveAndValidateRecipientEmail(req);
    }
}
