package org.egov.report.service;

import org.egov.report.repository.ReportEmailAuditRepository;
import org.junit.Before;
import org.junit.Test;
import org.springframework.http.HttpEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ReportExportCleanupSchedulerTest {

    private ReportEmailAuditRepository auditRepository;
    private RestTemplate restTemplate;
    private ReportExportCleanupScheduler scheduler;

    @Before
    public void setUp() {
        auditRepository = mock(ReportEmailAuditRepository.class);
        restTemplate = mock(RestTemplate.class);
        scheduler = new ReportExportCleanupScheduler(auditRepository, restTemplate);
        ReflectionTestUtils.setField(scheduler, "cleanupEnabled", true);
        ReflectionTestUtils.setField(scheduler, "filestoreEnabled", true);
        ReflectionTestUtils.setField(scheduler, "cleanupBatchSize", 100);
        ReflectionTestUtils.setField(scheduler, "filestoreHost", "http://egov-filestore.egov:8080");
        ReflectionTestUtils.setField(scheduler, "filestoreDeleteEndpoint", "/filestore/v1/files/_delete");
        ReflectionTestUtils.setField(scheduler, "deleteUserUuid", "42cc4e");
        ReflectionTestUtils.setField(scheduler, "deleteUserId", 111111L);
        ReflectionTestUtils.setField(scheduler, "deleteRoleCode", "SYSTEM");
    }

    @Test
    public void testCleanupDeletesExpiredFilesAndClearsAuditPointers() {
        List<String> ids = Arrays.asList("fs-old-1", "fs-old-2");
        Map<String, List<String>> expired = Collections.singletonMap("pb.amritsar", ids);
        when(auditRepository.findExpiredFileStoreIdsByTenant(anyLong(), eq(100))).thenReturn(expired);

        scheduler.cleanupExpiredReportExports();

        verify(restTemplate).postForObject(
                eq("http://egov-filestore.egov:8080/filestore/v1/files/_delete"),
                any(HttpEntity.class),
                eq(String.class));
        verify(auditRepository).clearExpiredFileReferences(eq("pb.amritsar"), eq(ids), anyLong());
    }

    @Test
    public void testCleanupDoesNothingWhenDisabled() {
        ReflectionTestUtils.setField(scheduler, "cleanupEnabled", false);
        scheduler.cleanupExpiredReportExports();
        verify(auditRepository, never()).findExpiredFileStoreIdsByTenant(anyLong(), anyInt());
        verify(restTemplate, never()).postForObject(anyString(), any(), eq(String.class));
    }
}
