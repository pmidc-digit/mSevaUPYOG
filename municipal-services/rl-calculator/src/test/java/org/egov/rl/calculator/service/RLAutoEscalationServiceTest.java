package org.egov.rl.calculator.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.calculator.producer.Producer;
import org.egov.rl.calculator.repository.DemandRepository;
import org.egov.rl.calculator.repository.ServiceRequestRepository;
import org.egov.rl.calculator.util.Configurations;
import org.egov.rl.calculator.util.PropertyUtil;
import org.egov.rl.calculator.util.RLConstants;
import org.egov.rl.calculator.web.models.AllotmentDetails;
import org.egov.rl.calculator.web.models.AllotmentRequest;
import org.egov.rl.calculator.web.models.AllotmentSearchResponse;
import org.egov.rl.calculator.web.models.RLProperty;
import org.egov.rl.calculator.web.models.RentRevision;
import org.egov.rl.calculator.web.models.User;
import org.egov.rl.calculator.web.models.UserDetailResponse;
import org.egov.rl.calculator.web.models.property.AuditDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RLAutoEscalationServiceTest {

    private static final ZoneId IST = ZoneId.of(RLConstants.TIME_ZONE);

    private ObjectMapper mapper;
    private UserService userService;
    private Configurations config;
    private ServiceRequestRepository serviceRequestRepository;
    private DemandRepository demandRepository;
    private Producer producer;
    private PropertyUtil propertyUtil;
    private RLAutoEscalationService service;

    @BeforeEach
    void setUp() {
        mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        userService = mock(UserService.class);
        config = new Configurations();
        config.setUpdateAllotmentTopic("update-rl-allotment");
        config.setRlServiceHost("http://localhost:8182");
        config.setRlSearchEndpoint("/rl-services/allotment/v1/_search");
        serviceRequestRepository = mock(ServiceRequestRepository.class);
        demandRepository = mock(DemandRepository.class);
        producer = mock(Producer.class);
        propertyUtil = mock(PropertyUtil.class);

        service = new RLAutoEscalationService(
                mapper, userService, config, serviceRequestRepository, demandRepository, producer, propertyUtil);
    }

    private static long istStartOfDay(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(IST).toInstant().toEpochMilli();
    }

    private ObjectNode buildAdditionalDetailsWithPropArray(Integer rootMonths, Integer propMonths, String propBaseRent) {
        ObjectNode root = mapper.createObjectNode();
        if (rootMonths != null) {
            root.put("incrementPeriodMonths", rootMonths);
        }
        ArrayNode propArray = mapper.createArrayNode();
        ObjectNode propNode = mapper.createObjectNode();
        propNode.put("feesPeriodCycle", "ANNUAL");
        if (propBaseRent != null) {
            propNode.put("baseRent", propBaseRent);
        }
        if (propMonths != null) {
            propNode.put("incrementPeriodMonths", propMonths);
        }
        propArray.add(propNode);
        root.set("propertyDetails", propArray);
        return root;
    }

    @Test
    void testEscalationUsesRootIncrementPeriodMonthsWhenPropertyDetailsArrayPresent() {
        long rev2023 = istStartOfDay(2023, 6, 30);
        long rev2026 = istStartOfDay(2026, 6, 30);
        long expected2029 = istStartOfDay(2029, 6, 30);
        long runAt2026Oct = istStartOfDay(2026, 10, 29);

        RentRevision initial = RentRevision.builder()
                .id("rev-1")
                .allotmentId("allot-1")
                .revisedRent(new BigDecimal("582.00"))
                .revisionDate(rev2023)
                .nextRevisionDate(rev2026)
                .incrementPercentage(new BigDecimal("15.00"))
                .tenantId("pb.jaitu")
                .active(true)
                .auditDetails(AuditDetails.builder().createdBy("user-1").createdTime(1000L).build())
                .build();

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-1")
                .applicationNumber("PB-RL-2026-27-002147")
                .propertyId("PROP-1")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(36, null, "582.00"))
                .build();
        allotment.addRentRevisionsItem(initial);

        service.processAllotmentEscalation(allotment, new RequestInfo(), runAt2026Oct);

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer).push(eq("update-rl-allotment"), captor.capture());
        verifyNoInteractions(propertyUtil);

        AllotmentDetails updated = captor.getValue().getAllotment().get(0);
        assertEquals(2, updated.getRentRevisions().size());
        assertFalse(Boolean.TRUE.equals(updated.getRentRevisions().get(0).getActive()));

        RentRevision escalated = updated.getRentRevisions().get(1);
        assertTrue(Boolean.TRUE.equals(escalated.getActive()));
        assertEquals(new BigDecimal("669.30"), escalated.getRevisedRent());
        assertEquals(rev2026, escalated.getRevisionDate());
        assertEquals(expected2029, escalated.getNextRevisionDate());
    }

    @Test
    void testEscalationFallsBackToPropertyDetailsIncrementPeriodMonths() {
        long rev2024 = istStartOfDay(2024, 6, 30);
        long rev2026 = istStartOfDay(2026, 6, 30);
        long expected2028 = istStartOfDay(2028, 6, 30);
        long runAt2026Oct = istStartOfDay(2026, 10, 29);

        RentRevision initial = RentRevision.builder()
                .id("rev-1")
                .allotmentId("allot-2")
                .revisedRent(new BigDecimal("1000.00"))
                .revisionDate(rev2024)
                .nextRevisionDate(rev2026)
                .incrementPercentage(new BigDecimal("10.00"))
                .tenantId("pb.jaitu")
                .active(true)
                .build();

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-2")
                .applicationNumber("PB-RL-2026-27-000002")
                .propertyId("PROP-2")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(null, 24, null))
                .build();
        allotment.addRentRevisionsItem(initial);

        service.processAllotmentEscalation(allotment, new RequestInfo(), runAt2026Oct);

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer).push(eq("update-rl-allotment"), captor.capture());

        RentRevision escalated = captor.getValue().getAllotment().get(0).getRentRevisions().get(1);
        assertEquals(new BigDecimal("1100.00"), escalated.getRevisedRent());
        assertEquals(expected2028, escalated.getNextRevisionDate());
    }

    @Test
    void testEscalationWithoutExistingRevisionsReadsRootAdditionalDetailsAndMdmsFallback() {
        long rev2026 = istStartOfDay(2026, 6, 30);
        long expected2029 = istStartOfDay(2029, 6, 30);
        long runAt2026Oct = istStartOfDay(2026, 10, 29);

        ObjectNode additionalDetails = buildAdditionalDetailsWithPropArray(36, null, "500.00");
        additionalDetails.put("incrementPercentage", "10");
        additionalDetails.put("nextRevisionDate", rev2026);

        when(propertyUtil.getCalculateAmount(eq("PROP-3"), any(), eq("pb.jaitu"), anyString()))
                .thenReturn(Collections.singletonList(RLProperty.builder().propertyId("PROP-3").baseRent("500").build()));

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-3")
                .applicationNumber("PB-RL-2026-27-000003")
                .propertyId("PROP-3")
                .tenantId("pb.jaitu")
                .additionalDetails(additionalDetails)
                .build();

        service.processAllotmentEscalation(allotment, new RequestInfo(), runAt2026Oct);

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer).push(eq("update-rl-allotment"), captor.capture());

        RentRevision escalated = captor.getValue().getAllotment().get(0).getRentRevisions().get(0);
        assertEquals(new BigDecimal("550.00"), escalated.getRevisedRent());
        assertEquals(rev2026, escalated.getRevisionDate());
        assertEquals(expected2029, escalated.getNextRevisionDate());
        assertTrue(Boolean.TRUE.equals(escalated.getActive()));
    }

    @Test
    void testMultiCycleCatchUpCompoundsMissedRevisionsAndMarksOnlyLatestActive() {
        long rev2023 = istStartOfDay(2023, 6, 30);
        long rev2024 = istStartOfDay(2024, 6, 30);
        long rev2025 = istStartOfDay(2025, 6, 30);
        long rev2026 = istStartOfDay(2026, 6, 30);
        long runAt2025Jul = istStartOfDay(2025, 7, 15);

        RentRevision initial = RentRevision.builder()
                .id("rev-0")
                .allotmentId("allot-4")
                .revisedRent(new BigDecimal("1000.00"))
                .revisionDate(rev2023)
                .nextRevisionDate(rev2024)
                .incrementPercentage(new BigDecimal("10.00"))
                .tenantId("pb.jaitu")
                .active(true)
                .build();

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-4")
                .applicationNumber("PB-RL-2026-27-000004")
                .propertyId("PROP-4")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(12, null, "1000.00"))
                .build();
        allotment.addRentRevisionsItem(initial);

        service.processAllotmentEscalation(allotment, new RequestInfo(), runAt2025Jul);

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer).push(eq("update-rl-allotment"), captor.capture());

        AllotmentDetails updated = captor.getValue().getAllotment().get(0);
        assertEquals(3, updated.getRentRevisions().size());
        assertFalse(Boolean.TRUE.equals(updated.getRentRevisions().get(0).getActive()));
        assertFalse(Boolean.TRUE.equals(updated.getRentRevisions().get(1).getActive()));
        assertEquals(new BigDecimal("1100.00"), updated.getRentRevisions().get(1).getRevisedRent());
        assertEquals(rev2025, updated.getRentRevisions().get(1).getNextRevisionDate());

        RentRevision latest = updated.getRentRevisions().get(2);
        assertTrue(Boolean.TRUE.equals(latest.getActive()));
        assertEquals(new BigDecimal("1210.00"), latest.getRevisedRent());
        assertEquals(rev2025, latest.getRevisionDate());
        assertEquals(rev2026, latest.getNextRevisionDate());
    }

    @Test
    void testNoEscalationBeforeNextRevisionDate() {
        long rev2023 = istStartOfDay(2023, 6, 30);
        long rev2026 = istStartOfDay(2026, 6, 30);
        long beforeRev2026 = istStartOfDay(2026, 6, 29);

        RentRevision initial = RentRevision.builder()
                .id("rev-1")
                .allotmentId("allot-5")
                .revisedRent(new BigDecimal("582.00"))
                .revisionDate(rev2023)
                .nextRevisionDate(rev2026)
                .incrementPercentage(new BigDecimal("15.00"))
                .tenantId("pb.jaitu")
                .active(true)
                .build();

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-5")
                .applicationNumber("PB-RL-2026-27-000005")
                .propertyId("PROP-5")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(36, null, "582.00"))
                .build();
        allotment.addRentRevisionsItem(initial);

        service.processAllotmentEscalation(allotment, new RequestInfo(), beforeRev2026);

        verifyNoInteractions(producer);
        assertEquals(1, allotment.getRentRevisions().size());
    }

    @Test
    void testBaseRentPrefersPropertyDetailsOverRootAndFallsBackToRootWhenMissing() {
        long rev2026 = istStartOfDay(2026, 10, 7);
        long runAt2026Dec = istStartOfDay(2026, 12, 4);

        ObjectNode preferProp = buildAdditionalDetailsWithPropArray(36, null, "1297");
        preferProp.put("baseRent", "1465");
        preferProp.put("incrementPercentage", "15");
        preferProp.put("nextRevisionDate", rev2026);

        AllotmentDetails allotWithPropRent = AllotmentDetails.builder()
                .id("allot-6")
                .applicationNumber("PB-RL-2026-27-000006")
                .propertyId("PROP-6")
                .tenantId("pb.jaitu")
                .additionalDetails(preferProp)
                .build();

        service.processAllotmentEscalation(allotWithPropRent, new RequestInfo(), runAt2026Dec);

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer, times(1)).push(eq("update-rl-allotment"), captor.capture());
        assertEquals(new BigDecimal("1491.55"),
                captor.getValue().getAllotment().get(0).getRentRevisions().get(0).getRevisedRent());

        ObjectNode fallbackRoot = buildAdditionalDetailsWithPropArray(36, null, null);
        fallbackRoot.put("baseRent", "1465");
        fallbackRoot.put("incrementPercentage", "15");
        fallbackRoot.put("nextRevisionDate", rev2026);

        AllotmentDetails allotWithRootOnly = AllotmentDetails.builder()
                .id("allot-7")
                .applicationNumber("PB-RL-2026-27-000007")
                .propertyId("PROP-7")
                .tenantId("pb.jaitu")
                .additionalDetails(fallbackRoot)
                .build();

        service.processAllotmentEscalation(allotWithRootOnly, new RequestInfo(), runAt2026Dec);

        verify(producer, times(2)).push(eq("update-rl-allotment"), captor.capture());
        assertEquals(new BigDecimal("1684.75"),
                captor.getValue().getAllotment().get(0).getRentRevisions().get(0).getRevisedRent());
    }

    @Test
    void testKafkaPushFailureRollsBackInMemoryRevisions() {
        long rev2023 = istStartOfDay(2023, 11, 20);
        long rev2026 = istStartOfDay(2026, 11, 20);
        long runAt2026Dec = istStartOfDay(2026, 12, 7);

        AuditDetails originalAudit = AuditDetails.builder()
                .createdBy("user-1")
                .createdTime(1000L)
                .lastModifiedBy("user-1")
                .lastModifiedTime(1000L)
                .build();
        RentRevision initial = RentRevision.builder()
                .id("rev-1")
                .allotmentId("allot-fail")
                .revisedRent(new BigDecimal("2590.00"))
                .revisionDate(rev2023)
                .nextRevisionDate(rev2026)
                .incrementPercentage(new BigDecimal("15.00"))
                .tenantId("pb.jaitu")
                .active(true)
                .auditDetails(originalAudit)
                .build();

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-fail")
                .applicationNumber("PB-RL-2026-27-000008")
                .propertyId("PROP-8")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(36, null, "2590.00"))
                .build();
        allotment.addRentRevisionsItem(initial);

        doThrow(new RuntimeException("Kafka unavailable"))
                .when(producer).push(eq("update-rl-allotment"), any(AllotmentRequest.class));

        assertThrows(RuntimeException.class,
                () -> service.processAllotmentEscalation(allotment, new RequestInfo(), runAt2026Dec));

        assertEquals(1, allotment.getRentRevisions().size());
        assertTrue(Boolean.TRUE.equals(allotment.getRentRevisions().get(0).getActive()));
        assertEquals("user-1", allotment.getRentRevisions().get(0).getAuditDetails().getLastModifiedBy());
        assertEquals(1000L, allotment.getRentRevisions().get(0).getAuditDetails().getLastModifiedTime());
    }

    @Test
    void testProcessAutoEscalationPaginatesAcrossMultiplePages() {
        User sysUser = User.builder().uuid("sys-uuid").roles(Collections.emptyList()).build();
        when(userService.searchSystemUser()).thenReturn(
                new UserDetailResponse(null, Collections.singletonList(sysUser)));
        when(demandRepository.getDistinctTenantIds()).thenReturn(Collections.singletonList("pb.jaitu"));

        long futureRev = istStartOfDay(2028, 1, 1);
        List<AllotmentDetails> page1 = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            AllotmentDetails item = AllotmentDetails.builder()
                    .id("id-" + i)
                    .applicationNumber("APP-" + i)
                    .tenantId("pb.jaitu")
                    .build();
            item.addRentRevisionsItem(RentRevision.builder()
                    .id("rev-" + i)
                    .revisedRent(new BigDecimal("1000.00"))
                    .revisionDate(istStartOfDay(2025, 1, 1))
                    .nextRevisionDate(futureRev)
                    .incrementPercentage(new BigDecimal("10.00"))
                    .active(true)
                    .build());
            page1.add(item);
        }

        AllotmentDetails pagedTarget = AllotmentDetails.builder()
                .id("9f9b35a5-c270-4d3a-813e-25f54785e30f")
                .applicationNumber("APP-201")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(36, null, "2590.00"))
                .build();
        pagedTarget.addRentRevisionsItem(RentRevision.builder()
                .id("92d728af-f2e0-5ee1-bd26-7fbdbb1ad0fd")
                .revisedRent(new BigDecimal("2590.00"))
                .revisionDate(istStartOfDay(2023, 11, 20))
                .nextRevisionDate(istStartOfDay(2026, 11, 20))
                .incrementPercentage(new BigDecimal("15.00"))
                .active(true)
                .build());

        when(serviceRequestRepository.fetchResult(argThat(sb -> sb != null && sb.toString().contains("offset=0")), any()))
                .thenReturn(Optional.of(AllotmentSearchResponse.builder().allotment(page1).build()));
        when(serviceRequestRepository.fetchResult(argThat(sb -> sb != null && sb.toString().contains("offset=200")), any()))
                .thenReturn(Optional.of(AllotmentSearchResponse.builder().allotment(Collections.singletonList(pagedTarget)).build()));

        service.processAutoEscalation();

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer, times(1)).push(eq("update-rl-allotment"), captor.capture());
        AllotmentDetails escalatedAllotment = captor.getValue().getAllotment().get(0);
        assertEquals("APP-201", escalatedAllotment.getApplicationNumber());
        assertEquals(new BigDecimal("2978.50"), escalatedAllotment.getRentRevisions().get(1).getRevisedRent());
        assertEquals(istStartOfDay(2029, 11, 20), escalatedAllotment.getRentRevisions().get(1).getNextRevisionDate());
    }

    @Test
    void testActiveRevisionWinsOverDeactivatedNewerRevisionDate() {
        long rev2023 = istStartOfDay(2023, 9, 9);
        long next2026 = istStartOfDay(2026, 9, 8);
        long rev2026 = istStartOfDay(2026, 9, 9);
        long next2029 = istStartOfDay(2029, 9, 9);
        long runAt2026Dec = istStartOfDay(2026, 12, 8);

        RentRevision deactivatedNewer = RentRevision.builder()
                .id("rev-stale-inactive")
                .allotmentId("allot-active-first")
                .revisedRent(new BigDecimal("7404.00"))
                .revisionDate(rev2026)
                .nextRevisionDate(next2029)
                .incrementPercentage(new BigDecimal("15.00"))
                .tenantId("pb.jaitu")
                .active(false)
                .auditDetails(AuditDetails.builder().createdTime(1000L).build())
                .build();

        RentRevision activeOlder = RentRevision.builder()
                .id("rev-active-older")
                .allotmentId("allot-active-first")
                .revisedRent(new BigDecimal("7404.00"))
                .revisionDate(rev2023)
                .nextRevisionDate(next2026)
                .incrementPercentage(new BigDecimal("15.00"))
                .tenantId("pb.jaitu")
                .active(true)
                .auditDetails(AuditDetails.builder().createdTime(2000L).build())
                .build();

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-active-first")
                .applicationNumber("PB-RL-2026-27-002192")
                .propertyId("PROP-200")
                .tenantId("pb.jaitu")
                .additionalDetails(buildAdditionalDetailsWithPropArray(36, null, "7404.00"))
                .build();
        allotment.addRentRevisionsItem(deactivatedNewer);
        allotment.addRentRevisionsItem(activeOlder);

        service.processAllotmentEscalation(allotment, new RequestInfo(), runAt2026Dec);

        ArgumentCaptor<AllotmentRequest> captor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer).push(eq("update-rl-allotment"), captor.capture());

        List<RentRevision> updatedRevs = captor.getValue().getAllotment().get(0).getRentRevisions();
        assertEquals(3, updatedRevs.size());
        assertFalse(Boolean.TRUE.equals(updatedRevs.get(0).getActive()));
        assertFalse(Boolean.TRUE.equals(updatedRevs.get(1).getActive()));

        RentRevision escalated = updatedRevs.get(2);
        assertTrue(Boolean.TRUE.equals(escalated.getActive()));
        assertEquals(new BigDecimal("8514.60"), escalated.getRevisedRent());
        assertEquals(next2026, escalated.getRevisionDate());
        assertEquals(istStartOfDay(2029, 9, 8), escalated.getNextRevisionDate());
    }

    @Test
    void testGetActiveRentPrefersActiveRevisionAndPreservesHistoricalLookup() {
        long rev2023 = istStartOfDay(2023, 9, 9);
        long rev2026Sep8 = istStartOfDay(2026, 9, 8);
        long rev2026Sep9 = istStartOfDay(2026, 9, 9);

        AllotmentDetails allotment = AllotmentDetails.builder()
                .id("allot-calc")
                .build();
        allotment.addRentRevisionsItem(RentRevision.builder()
                .id("rev-stale-inactive")
                .revisedRent(new BigDecimal("7404.00"))
                .revisionDate(rev2026Sep9)
                .active(false)
                .build());
        allotment.addRentRevisionsItem(RentRevision.builder()
                .id("rev-2023-inactive")
                .revisedRent(new BigDecimal("7404.00"))
                .revisionDate(rev2023)
                .active(false)
                .build());
        allotment.addRentRevisionsItem(RentRevision.builder()
                .id("rev-2026-active")
                .revisedRent(new BigDecimal("8514.60"))
                .revisionDate(rev2026Sep8)
                .active(true)
                .build());

        CalculationService calculationService = new CalculationService();
        BigDecimal currentPeriodRent = calculationService.getActiveRent(
                allotment, istStartOfDay(2026, 12, 1), new BigDecimal("7404.00"));
        assertEquals(new BigDecimal("8514.60"), currentPeriodRent);

        BigDecimal historicalPeriodRent = calculationService.getActiveRent(
                allotment, istStartOfDay(2025, 11, 1), new BigDecimal("5000.00"));
        assertEquals(new BigDecimal("7404.00"), historicalPeriodRent);
    }
}
