package org.egov.report.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.encryption.EncryptionService;
import org.egov.encryption.audit.AuditService;
import org.egov.report.repository.ReportRepository;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.ReportRequest;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ReportDataHelperTest {

    private ReportRepository reportRepository;
    private EncryptionService encryptionService;
    private AuditService auditService;
    private ReportDataHelper reportDataHelper;

    @Before
    public void setUp() {
        reportRepository = mock(ReportRepository.class);
        encryptionService = mock(EncryptionService.class);
        auditService = mock(AuditService.class);
        reportDataHelper = new ReportDataHelper(reportRepository, encryptionService, auditService, new ObjectMapper());
        ReflectionTestUtils.setField(reportDataHelper, "decryptionBatchSize", 2);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testBatchDecryptionPartitionsLargeResults() throws Exception {
        ReportRequest req = new ReportRequest();
        RequestInfo ri = new RequestInfo();
        ri.setUserInfo(User.builder().id(1L).uuid("u-1").type("EMPLOYEE").build());
        req.setRequestInfo(ri);

        ReportDefinition def = new ReportDefinition();
        ReflectionTestUtils.setField(def, "decryptionPathId", "pt-decrypt");

        List<Map<String, Object>> rawRows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Map<String, Object> m = new HashMap<>();
            m.put("uuid", "id-" + i);
            rawRows.add(m);
        }

        when(reportRepository.getData(req, def, "auth-1", false, true)).thenReturn(rawRows);
        when(encryptionService.decryptJson(anyList(), eq("pt-decrypt"), any(User.class), eq(Map.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<Map<String, Object>> result = reportDataHelper.fetchAndDecryptRows(req, def, "auth-1", false, true);

        assertEquals(5, result.size());
        // 5 rows with batchSize=2 -> 3 decryption calls (2, 2, 1)
        verify(encryptionService, times(3)).decryptJson(anyList(), eq("pt-decrypt"), any(User.class), eq(Map.class));
        verify(auditService, times(1)).audit(eq("u-1"), anyLong(), eq("Report"), any(), any());
    }
}
