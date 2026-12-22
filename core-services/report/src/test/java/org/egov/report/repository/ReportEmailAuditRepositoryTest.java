package org.egov.report.repository;

import org.egov.report.model.ReportEmailLog;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class ReportEmailAuditRepositoryTest {

    private NamedParameterJdbcTemplate namedParameterJdbcTemplate;
    private ReportEmailAuditRepository auditRepository;

    @Before
    public void setUp() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        namedParameterJdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        auditRepository = new ReportEmailAuditRepository(jdbcTemplate);
        ReflectionTestUtils.setField(auditRepository, "namedParameterJdbcTemplate", namedParameterJdbcTemplate);
    }

    @Test
    public void testSaveQueuedLogInsertsRecord() {
        ReportEmailLog logEntry = ReportEmailLog.builder()
                .id("log-1")
                .tenantId("pb.amritsar")
                .moduleName("PT")
                .reportName("DailyCollection")
                .recipientEmail("asha@punjab.gov.in")
                .userUuid("u-1")
                .userName("Asha")
                .userType("EMPLOYEE")
                .fromDate("2026-01-01")
                .toDate("2026-01-20")
                .status("QUEUED")
                .createdTime(1000L)
                .build();

        auditRepository.saveQueuedLog(logEntry);

        ArgumentCaptor<MapSqlParameterSource> captor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(namedParameterJdbcTemplate).update(contains("INSERT INTO eg_report_email_log"), captor.capture());
        assertEquals("log-1", captor.getValue().getValue("id"));
        assertEquals("DailyCollection", captor.getValue().getValue("reportName"));
        assertEquals("asha@punjab.gov.in", captor.getValue().getValue("recipientEmail"));
        assertEquals("QUEUED", captor.getValue().getValue("status"));
    }

    @Test
    public void testUpdateLogOutcomeIsFaultIsolatedWhenDbFails() {
        when(namedParameterJdbcTemplate.update(anyString(), any(MapSqlParameterSource.class)))
                .thenThrow(new RuntimeException("DB unavailable"));

        // Should swallow exception cleanly without breaking caller
        auditRepository.updateLogOutcome("log-1", "SENT", 10, "report.csv", 512L, Boolean.FALSE, null);

        verify(namedParameterJdbcTemplate).update(contains("UPDATE eg_report_email_log"), any(MapSqlParameterSource.class));
    }
}
