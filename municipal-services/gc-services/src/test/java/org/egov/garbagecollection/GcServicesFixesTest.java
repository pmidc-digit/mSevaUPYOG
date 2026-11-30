package org.egov.garbagecollection;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.*;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.garbagecollection.config.GCConfiguration;
import org.egov.garbagecollection.producer.GCProducer;
import org.egov.garbagecollection.repository.ServiceRequestRepository;
import org.egov.garbagecollection.repository.builder.GcQueryBuilder;
import org.egov.garbagecollection.service.EnrichmentService;
import org.egov.garbagecollection.service.WorkflowNotificationService;
import org.egov.garbagecollection.util.GcServicesUtil;
import org.egov.garbagecollection.util.NotificationUtil;
import org.egov.garbagecollection.web.models.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

public class GcServicesFixesTest {

    @Test
    public void testGcQueryBuilderPlainSearchAndUserIds() {
        GcQueryBuilder qb = new GcQueryBuilder();
        GCConfiguration cfg = new GCConfiguration();
        cfg.setDefaultLimit(10);
        cfg.setDefaultOffset(0);
        cfg.setMaxLimit(100);
        cfg.setStateLevelTenantId("pb");
        GcServicesUtil util = mock(GcServicesUtil.class);

        ReflectionTestUtils.setField(qb, "config", cfg);
        ReflectionTestUtils.setField(qb, "gcServicesUtil", util);

        List<Object> params = new ArrayList<>();
        SearchCriteria userCriteria = SearchCriteria.builder()
                .tenantId("pb.amritsar")
                .userIds(Collections.singleton("user-uuid-1"))
                .build();
        String searchSql = qb.getSearchQueryString(userCriteria, params, new RequestInfo(), false);
        assertTrue(searchSql.contains("connectionholder.userid in"));

        List<Object> zeroLimitParams = new ArrayList<>();
        SearchCriteria zeroLimitCriteria = SearchCriteria.builder()
                .tenantId("pb.amritsar")
                .limit(0)
                .build();
        String zeroLimitSql = qb.getSearchQueryStringForPlainSearch(zeroLimitCriteria, zeroLimitParams, new RequestInfo());
        assertNotNull(zeroLimitSql);
        assertTrue(zeroLimitSql.contains("ORDER BY gc.appCreatedDate"));

        List<Object> pagedParams = new ArrayList<>();
        SearchCriteria pagedCriteria = SearchCriteria.builder()
                .tenantId("pb.amritsar")
                .limit(5)
                .offset(0)
                .build();
        String pagedSql = qb.getSearchQueryStringForPlainSearch(pagedCriteria, pagedParams, new RequestInfo());
        assertTrue(pagedSql.contains("ORDER BY gc.appCreatedDate"));
    }

    @Test
    public void testEnrichmentServicePreservesConnectionsWhenPropertyIdsEmpty() {
        EnrichmentService service = new EnrichmentService();
        ReflectionTestUtils.setField(service, "mapper", new ObjectMapper());

        GarbageConnection conn = new GarbageConnection();
        conn.setConnectionNo("GC-1");
        conn.setApplicationStatus("CONNECTION_ACTIVATED");

        List<GarbageConnection> filtered = service.filterConnections(Collections.singletonList(conn));
        assertEquals(1, filtered.size());

        List<GarbageConnection> enriched = service.enrichPropertyDetails(
                Collections.singletonList(conn),
                SearchCriteria.builder().tenantId("pb.amritsar").build(),
                new RequestInfo());
        assertEquals(1, enriched.size());
        assertSame(conn, enriched.get(0));
    }

    @Test
    public void testNotificationUtilComplianceAndSafety() {
        NotificationUtil util = new NotificationUtil();
        GCConfiguration cfg = new GCConfiguration();
        cfg.setIsLocalizationStateLevel(true);
        cfg.setLocalizationHost("http://loc");
        cfg.setLocalizationContextPath("/localization");
        cfg.setLocalizationSearchEndpoint("/messages/_search");
        cfg.setIsEmailNotificationEnabled(true);
        cfg.setEmailNotifTopic("email-topic");
        GCProducer producer = mock(GCProducer.class);
        doThrow(new RuntimeException("kafka failure")).when(producer).push(anyString(), anyString(), any());

        ReflectionTestUtils.setField(util, "config", cfg);
        ReflectionTestUtils.setField(util, "producer", producer);

        RequestInfo reqInfo = RequestInfo.builder().msgId("msg|pa_IN").build();
        String uri = util.getUri("pb.amritsar", reqInfo).toString();
        assertTrue(uri.contains("locale=pa_IN"));
        assertTrue(uri.contains("tenantId=pb"));

        assertNull(util.getMessageTemplate("UNKNOWN_CODE", "{\"messages\":[]}"));

        User citizen = User.builder().type("CITIZEN").roles(Collections.singletonList(Role.builder().code("CITIZEN").build())).build();
        User employee = User.builder().type("EMPLOYEE").roles(Collections.singletonList(Role.builder().code("GC_CLERK").build())).build();
        assertEquals("Citizen", util.resolveFallbackRecipientName(citizen));
        assertEquals("Employee", util.resolveFallbackRecipientName(employee));

        assertEquals("Notice", util.applyDynamicComments("Notice Additional Comments: {Remarks}", "   "));
        assertTrue(util.applyDynamicComments("Notice Remarks: {Remarks}", "Valid note").contains("Valid note"));

        Map<String, String> emailMap = new LinkedHashMap<>();
        emailMap.put("9999999999", "invalid-email");
        emailMap.put("8888888888", "valid@example.com");
        List<EmailRequest> emails = util.createEmailRequest(
                GarbageConnectionRequest.builder().requestInfo(reqInfo).build(),
                "<h2>Title</h2>Body {MOBILE_NUMBER}",
                emailMap);
        assertEquals(1, emails.size());
        assertEquals("Title", emails.get(0).getEmail().getSubject());
        assertEquals("Body 8888888888", emails.get(0).getEmail().getBody());

        assertDoesNotThrow(() -> util.sendEmail(emails));
        verify(producer, times(1)).push(eq("email-topic"), anyString(), any());
    }

    @Test
    public void testWorkflowNotificationGetReceiptNumberHandlesEmptyPayments() {
        WorkflowNotificationService service = new WorkflowNotificationService();
        ServiceRequestRepository repo = mock(ServiceRequestRepository.class);
        GcServicesUtil util = mock(GcServicesUtil.class);

        ReflectionTestUtils.setField(service, "serviceRequestRepository", repo);
        ReflectionTestUtils.setField(service, "gcServicesUtil", util);
        ReflectionTestUtils.setField(service, "mapper", new ObjectMapper());

        when(util.getcollectionURL()).thenReturn(new StringBuilder("http://col/"));
        when(repo.fetchResult(any(), any())).thenReturn(Collections.singletonMap("Payments", Collections.emptyList()));

        GarbageConnection conn = new GarbageConnection();
        conn.setApplicationNo("GC-APP-1");
        conn.setTenantId("pb.amritsar");
        GarbageConnectionRequest req = GarbageConnectionRequest.builder()
                .garbageConnection(conn)
                .requestInfo(new RequestInfo())
                .build();

        assertEquals("", service.getReceiptNumber(req));
    }
}
