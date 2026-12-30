package org.egov.report.repository;

import org.egov.report.model.ReportEmailLog;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
                .cacheKey("abc123")
                .build();

        auditRepository.saveQueuedLog(logEntry);

        ArgumentCaptor<MapSqlParameterSource> captor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(namedParameterJdbcTemplate).update(contains("INSERT INTO eg_report_email_log"), captor.capture());
        assertEquals("log-1", captor.getValue().getValue("id"));
        assertEquals("DailyCollection", captor.getValue().getValue("reportName"));
        assertEquals("asha@punjab.gov.in", captor.getValue().getValue("recipientEmail"));
        assertEquals("QUEUED", captor.getValue().getValue("status"));
        assertEquals("abc123", captor.getValue().getValue("cacheKey"));
    }

    @Test
    public void testUpdateLogOutcomeIsFaultIsolatedWhenDbFails() {
        when(namedParameterJdbcTemplate.update(anyString(), any(MapSqlParameterSource.class)))
                .thenThrow(new RuntimeException("DB unavailable"));

        // Should swallow exception cleanly without breaking caller
        auditRepository.updateLogOutcome("log-1", "SENT", 10, "report.xlsx", 512L, Boolean.FALSE, null);

        verify(namedParameterJdbcTemplate).update(contains("UPDATE eg_report_email_log"), any(MapSqlParameterSource.class));
    }

    @Test
    public void testFindValidCachedExportMapsRow() {
        Map<String, Object> row = new HashMap<>();
        row.put("tenant_id", "pb.amritsar");
        row.put("file_store_id", "fs-99");
        row.put("file_store_url", "https://minio/fs-99");
        row.put("file_name", "Daily.xlsx");
        row.put("row_count", 42);
        row.put("expires_at", 9999999999L);

        when(namedParameterJdbcTemplate.queryForList(contains("file_store_id IS NOT NULL"), any(MapSqlParameterSource.class)))
                .thenReturn(Collections.singletonList(row));

        ReportEmailAuditRepository.CachedExport cached = auditRepository.findValidCachedExport("hash-1", 5000L);
        assertNotNull(cached);
        assertEquals("fs-99", cached.getFileStoreId());
        assertEquals("https://minio/fs-99", cached.getFileStoreUrl());
        assertEquals(Integer.valueOf(42), cached.getRowCount());
    }

    @Test
    public void testFindExpiredAndClearFileReferencesGroupsByTenant() {
        Map<String, Object> r1 = new HashMap<>();
        r1.put("tenant_id", "pb.amritsar");
        r1.put("file_store_id", "fs-1");
        Map<String, Object> r2 = new HashMap<>();
        r2.put("tenant_id", "pb.amritsar");
        r2.put("file_store_id", "fs-2");

        when(namedParameterJdbcTemplate.queryForList(contains("NOT EXISTS"), any(MapSqlParameterSource.class)))
                .thenReturn(Arrays.asList(r1, r2));
        when(namedParameterJdbcTemplate.update(contains("SET file_store_id = NULL"), any(MapSqlParameterSource.class)))
                .thenReturn(2);

        Map<String, List<String>> expired = auditRepository.findExpiredFileStoreIdsByTenant(10000L, 100);
        assertEquals(1, expired.size());
        assertEquals(Arrays.asList("fs-1", "fs-2"), expired.get("pb.amritsar"));

        int cleared = auditRepository.clearExpiredFileReferences("pb.amritsar", expired.get("pb.amritsar"), 10000L);
        assertEquals(2, cleared);
    }
}
