package org.egov.report.service;

import org.egov.ReportApp;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.domain.model.ReportDefinitions;
import org.egov.report.repository.ReportRepository;
import org.egov.swagger.model.ColumnDetail.TypeEnum;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.ReportRequest;
import org.egov.swagger.model.ReportResponse;
import org.egov.swagger.model.SearchParam;
import org.egov.swagger.model.SourceColumn;
import org.egov.tracer.model.CustomException;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class ReportServiceTest {

    private ReportService reportService;
    private ReportRepository reportRepository;
    private ReportDataHelper reportDataHelper;
    private ReportEmailService reportEmailService;
    private ReportDefinition definition;

    @Before
    public void setUp() {
        reportService = new ReportService();
        reportRepository = mock(ReportRepository.class);
        reportDataHelper = mock(ReportDataHelper.class);
        reportEmailService = mock(ReportEmailService.class);

        ReflectionTestUtils.setField(reportService, "reportRepository", reportRepository);
        ReflectionTestUtils.setField(reportService, "reportDataHelper", reportDataHelper);
        ReflectionTestUtils.setField(reportService, "reportEmailService", reportEmailService);

        definition = new ReportDefinition();
        definition.setModuleName("PT");
        definition.setReportName("DailyCollection");
        definition.setQuery("SELECT receiptno FROM pt_receipts");

        SourceColumn col = new SourceColumn();
        col.setName("receiptno");
        col.setLabel("Receipt No");
        col.setType(TypeEnum.STRING);
        definition.setSourceColumns(Collections.singletonList(col));

        ReportDefinitions defs = new ReportDefinitions();
        defs.setReportDefinitions(Collections.singletonList(definition));
        new ReportApp(null).setReportDefinitions(defs);
    }

    private ReportRequest buildRequest(String email) {
        ReportRequest req = new ReportRequest();
        req.setTenantId("pb.amritsar");
        req.setReportName("DailyCollection");
        RequestInfo ri = new RequestInfo();
        ri.setAuthToken("token-1");
        ri.setUserInfo(User.builder().id(1L).uuid("u-1").emailId(email).name("Test User").build());
        req.setRequestInfo(ri);

        SearchParam from = new SearchParam();
        from.setName("fromDate");
        from.setInput("2026-01-01");
        SearchParam to = new SearchParam();
        to.setName("toDate");
        to.setInput("2026-01-10");
        req.setSearchParams(Arrays.asList(from, to));
        return req;
    }

    @Test
    public void testGetReportDataInlineWhenWithin15Days() {
        ReportRequest req = buildRequest("user@punjab.gov.in");
        when(reportEmailService.isDateRangeExceedingMaxDays(req)).thenReturn(false);

        Map<String, Object> row = new HashMap<>();
        row.put("receiptno", "REC-001");
        List<Map<String, Object>> rawRows = Collections.singletonList(row);
        when(reportDataHelper.fetchAndDecryptRows(req, definition, "token-1", true)).thenReturn(rawRows);
        when(reportDataHelper.extractTabularRows(definition.getSourceColumns(), rawRows))
                .thenReturn(Collections.singletonList(Collections.singletonList("REC-001")));

        ReportResponse response = reportService.getReportData(req, "PT", "DailyCollection", "token-1");

        assertEquals(1, response.getReportData().size());
        assertEquals("REC-001", response.getReportData().get(0).get(0));
        assertNull(response.getEmailQueued());
        verify(reportEmailService, never()).generateAndSendReportEmailAsync(any(), any(), any(), any(), any());
    }

    @Test
    public void testGetReportDataQueuesEmailWhenExceeding15Days() {
        ReportRequest req = buildRequest("user@punjab.gov.in");
        when(reportEmailService.isDateRangeExceedingMaxDays(req)).thenReturn(true);
        when(reportEmailService.getMaxInlineDays()).thenReturn(15L);
        when(reportEmailService.resolveAndValidateRecipientEmail(req.getRequestInfo(), "pb.amritsar"))
                .thenReturn("user@punjab.gov.in");
        when(reportEmailService.recordQueuedEmailLog(req, definition, "PT", "user@punjab.gov.in"))
                .thenReturn("log-uuid-1");

        ReportResponse response = reportService.getReportData(req, "PT", "DailyCollection", "token-1");

        assertEquals(Boolean.TRUE, response.getEmailQueued());
        assertTrue(response.getReportData().isEmpty());
        assertTrue(response.getMessage().contains("user@punjab.gov.in"));
        verify(reportEmailService).recordQueuedEmailLog(req, definition, "PT", "user@punjab.gov.in");
        verify(reportEmailService).generateAndSendReportEmailAsync(
                eq(req), eq(definition), eq("PT"), eq("token-1"), eq("user@punjab.gov.in"), eq("log-uuid-1"));
        verify(reportDataHelper, never()).fetchAndDecryptRows(any(), any(), any(), anyBoolean());
    }

    @Test(expected = CustomException.class)
    public void testGetReportDataThrowsWhenExceeding15DaysWithoutEmail() {
        ReportRequest req = buildRequest(null);
        when(reportEmailService.isDateRangeExceedingMaxDays(req)).thenReturn(true);
        when(reportEmailService.resolveAndValidateRecipientEmail(req.getRequestInfo(), "pb.amritsar"))
                .thenThrow(new CustomException("EMAIL_REQUIRED_FOR_LARGE_REPORT", "Missing email"));

        reportService.getReportData(req, "PT", "DailyCollection", "token-1");
    }

    @Test
    public void testGetReportDataTotalReturnsRepositoryCount() {
        ReportRequest req = buildRequest("user@punjab.gov.in");
        when(reportRepository.getTotalCount(req, definition, "token-1")).thenReturn(128L);

        Long total = reportService.getReportDataTotal(req, "PT", "DailyCollection", "token-1");

        assertEquals(Long.valueOf(128L), total);
        verify(reportRepository).getTotalCount(req, definition, "token-1");
    }
}
