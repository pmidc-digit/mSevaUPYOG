package org.egov.rl.calculator.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.calculator.repository.Repository;
import org.egov.rl.calculator.util.CalculatorConstants;
import org.egov.rl.calculator.util.Configurations;
import org.egov.rl.calculator.util.PropertyUtil;
import org.egov.rl.calculator.util.RLConstants;
import org.egov.rl.calculator.web.models.AllotmentDetails;
import org.egov.rl.calculator.web.models.GetBillCriteria;
import org.egov.rl.calculator.web.models.demand.Demand;
import org.egov.rl.calculator.web.models.demand.DemandDetail;
import org.egov.rl.calculator.web.models.demand.DemandResponse;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DemandServiceAdhocRebateTest {

    private static final ZoneId IST = ZoneId.of(RLConstants.TIME_ZONE);
    private static final String TENANT = "pb.jaitu";
    private static final String APP_NO = "PB-RL-2026-27-000100";

    private ObjectMapper mapper;
    private Repository serviceRequestRepository;
    private PropertyUtil propertyUtil;
    private DemandService demandService;

    @BeforeEach
    void setUp() {
        mapper = new ObjectMapper();
        serviceRequestRepository = mock(Repository.class);
        propertyUtil = mock(PropertyUtil.class);
        when(propertyUtil.getDemandSearchUrl(any(GetBillCriteria.class)))
                .thenReturn(new StringBuilder("http://localhost:8080/billing-service/demand/_search"));

        demandService = new DemandService();
        ReflectionTestUtils.setField(demandService, "config", new Configurations());
        ReflectionTestUtils.setField(demandService, "mapper", mapper);
        ReflectionTestUtils.setField(demandService, "serviceRequestRepository", serviceRequestRepository);
        ReflectionTestUtils.setField(demandService, "utill", propertyUtil);
        ReflectionTestUtils.setField(demandService, "calculationService", new CalculationService());
    }

    private static long istStartOfDay(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(IST).toInstant().toEpochMilli();
    }

    private Demand rentDemand(String id, int year, int month, String taxAmount, String collectedAmount) {
        long from = istStartOfDay(year, month, 1);
        long to = istStartOfDay(year, month, 28);
        List<DemandDetail> details = new ArrayList<>();
        details.add(DemandDetail.builder()
                .id(id + "-rent")
                .demandId(id)
                .tenantId(TENANT)
                .taxHeadMasterCode(RLConstants.RENT_LEASE_FEE_RL_APPLICATION)
                .taxAmount(new BigDecimal(taxAmount))
                .collectionAmount(new BigDecimal(collectedAmount))
                .build());
        return Demand.builder()
                .id(id)
                .tenantId(TENANT)
                .consumerCode(APP_NO)
                .status(Demand.DemandStatusEnum.ACTIVE)
                .ispaymentcompleted(false)
                .taxPeriodFrom(from)
                .taxPeriodTo(to)
                .demandDetails(details)
                .minimumAmountPayable(new BigDecimal(taxAmount))
                .build();
    }

    private AllotmentDetails allotmentWithAdhoc(String penalty, String rebate) {
        ObjectNode details = mapper.createObjectNode();
        if (penalty != null) {
            details.put(CalculatorConstants.ADHOC_PENALTY_KEY, penalty);
        }
        if (rebate != null) {
            details.put(CalculatorConstants.ADHOC_REBATE_KEY, rebate);
        }
        return AllotmentDetails.builder()
                .id("allot-1")
                .applicationNumber(APP_NO)
                .tenantId(TENANT)
                .additionalDetails(details)
                .build();
    }

    private void stubBillingLookup(List<Demand> storedDemands) {
        when(serviceRequestRepository.fetchResult(any(StringBuilder.class), any()))
                .thenAnswer(invocation -> {
                    List<Demand> copies = new ArrayList<>();
                    for (Demand d : storedDemands) {
                        copies.add(mapper.convertValue(mapper.valueToTree(d), Demand.class));
                    }
                    return DemandResponse.builder().demands(copies).build();
                });
    }

    private static BigDecimal taxHeadAmount(Demand demand, String headCode) {
        return demand.getDemandDetails().stream()
                .filter(d -> headCode.equalsIgnoreCase(d.getTaxHeadMasterCode()))
                .map(DemandDetail::getTaxAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void testDistributesRebateAcrossMultipleUnpaidDemandsOldestFirst() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "0.00");
        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "0.00");
        Demand d3 = rentDemand("d3", 2026, 11, "100.00", "0.00");
        Demand d4 = rentDemand("d4", 2026, 12, "100.00", "0.00");
        List<Demand> existing = Arrays.asList(d4, d2, d1, d3); // intentionally unsorted input
        stubBillingLookup(existing);

        Map<String, Demand> toUpdate = new LinkedHashMap<>();
        Map<String, Demand> kept = new LinkedHashMap<>();

        demandService.syncAdhocCharges(allotmentWithAdhoc(null, "270"), existing,
                new RequestInfo(), Collections.emptyList(), toUpdate, kept);

        assertEquals(3, toUpdate.size());
        assertTrue(toUpdate.containsKey("d1"));
        assertTrue(toUpdate.containsKey("d2"));
        assertTrue(toUpdate.containsKey("d3"));
        assertFalse(toUpdate.containsKey("d4"));

        assertEquals(0, new BigDecimal("-100.00").compareTo(taxHeadAmount(toUpdate.get("d1"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, BigDecimal.ZERO.compareTo(toUpdate.get("d1").getMinimumAmountPayable()));

        assertEquals(0, new BigDecimal("-100.00").compareTo(taxHeadAmount(toUpdate.get("d2"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, BigDecimal.ZERO.compareTo(toUpdate.get("d2").getMinimumAmountPayable()));

        assertEquals(0, new BigDecimal("-70.00").compareTo(taxHeadAmount(toUpdate.get("d3"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("30.00").compareTo(toUpdate.get("d3").getMinimumAmountPayable()));
    }

    @Test
    void testRejectsRebateExceedingTotalUnpaidAcrossAllDemands() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "0.00");
        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "0.00");
        Demand d3 = rentDemand("d3", 2026, 11, "100.00", "0.00");
        Demand d4 = rentDemand("d4", 2026, 12, "100.00", "0.00");
        List<Demand> existing = Arrays.asList(d1, d2, d3, d4);

        CustomException ex = assertThrows(CustomException.class, () ->
                demandService.syncAdhocCharges(allotmentWithAdhoc(null, "450"), existing,
                        new RequestInfo(), Collections.emptyList(), new LinkedHashMap<>(), new LinkedHashMap<>()));

        assertEquals("RL_ADHOC_REBATE_INVALID_AMOUNT", ex.getCode());
        verifyNoInteractions(serviceRequestRepository);
    }

    @Test
    void testPartialPaymentCapsPerDemandRebateToRemainingBalance() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "40.00"); // 60 remaining
        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "0.00");
        Demand d3 = rentDemand("d3", 2026, 11, "100.00", "0.00");
        Demand d4 = rentDemand("d4", 2026, 12, "100.00", "0.00");
        List<Demand> existing = Arrays.asList(d1, d2, d3, d4);
        stubBillingLookup(existing);

        Map<String, Demand> toUpdate = new LinkedHashMap<>();
        demandService.syncAdhocCharges(allotmentWithAdhoc(null, "270"), existing,
                new RequestInfo(), Collections.emptyList(), toUpdate, new LinkedHashMap<>());

        assertEquals(4, toUpdate.size());
        assertEquals(0, new BigDecimal("-60.00").compareTo(taxHeadAmount(toUpdate.get("d1"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("-100.00").compareTo(taxHeadAmount(toUpdate.get("d2"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("-100.00").compareTo(taxHeadAmount(toUpdate.get("d3"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("-10.00").compareTo(taxHeadAmount(toUpdate.get("d4"), CalculatorConstants.RL_ADHOC_REBATE)));
    }

    @Test
    void testReducingRebateUpdatesAndRemovesPreviouslyDistributedSlices() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "0.00");
        d1.getDemandDetails().add(DemandDetail.builder().id("d1-reb").demandId("d1").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-100.00"))
                .collectionAmount(BigDecimal.ZERO).build());
        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "0.00");
        d2.getDemandDetails().add(DemandDetail.builder().id("d2-reb").demandId("d2").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-100.00"))
                .collectionAmount(BigDecimal.ZERO).build());
        Demand d3 = rentDemand("d3", 2026, 11, "100.00", "0.00");
        d3.getDemandDetails().add(DemandDetail.builder().id("d3-reb").demandId("d3").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-70.00"))
                .collectionAmount(BigDecimal.ZERO).build());
        Demand d4 = rentDemand("d4", 2026, 12, "100.00", "0.00");

        List<Demand> existing = Arrays.asList(d1, d2, d3, d4);
        stubBillingLookup(existing);

        Map<String, Demand> toUpdate = new LinkedHashMap<>();
        demandService.syncAdhocCharges(allotmentWithAdhoc(null, "150"), existing,
                new RequestInfo(), Collections.emptyList(), toUpdate, new LinkedHashMap<>());

        assertFalse(toUpdate.containsKey("d1")); // stayed -100
        assertTrue(toUpdate.containsKey("d2"));
        assertTrue(toUpdate.containsKey("d3"));
        assertFalse(toUpdate.containsKey("d4"));

        assertEquals(0, new BigDecimal("-50.00").compareTo(taxHeadAmount(toUpdate.get("d2"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("50.00").compareTo(toUpdate.get("d2").getMinimumAmountPayable()));

        boolean d3HasRebate = toUpdate.get("d3").getDemandDetails().stream()
                .anyMatch(det -> CalculatorConstants.RL_ADHOC_REBATE.equalsIgnoreCase(det.getTaxHeadMasterCode()));
        assertFalse(d3HasRebate);
        assertEquals(0, new BigDecimal("100.00").compareTo(toUpdate.get("d3").getMinimumAmountPayable()));
    }

    @Test
    void testAdhocPenaltyGoesToLatestDemandAndDoesNotInflateRebateCapacity() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "0.00");
        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "0.00");
        Demand d3 = rentDemand("d3", 2026, 11, "100.00", "0.00");
        Demand d4 = rentDemand("d4", 2026, 12, "100.00", "0.00");
        List<Demand> existing = Arrays.asList(d1, d2, d3, d4);
        stubBillingLookup(existing);

        CustomException ex = assertThrows(CustomException.class, () ->
                demandService.syncAdhocCharges(allotmentWithAdhoc("50", "420"), existing,
                        new RequestInfo(), Collections.emptyList(), new LinkedHashMap<>(), new LinkedHashMap<>()));
        assertEquals("RL_ADHOC_REBATE_INVALID_AMOUNT", ex.getCode());

        Map<String, Demand> toUpdate = new LinkedHashMap<>();
        demandService.syncAdhocCharges(allotmentWithAdhoc("50", "270"), existing,
                new RequestInfo(), Collections.emptyList(), toUpdate, new LinkedHashMap<>());

        assertEquals(4, toUpdate.size());
        assertEquals(0, new BigDecimal("-100.00").compareTo(taxHeadAmount(toUpdate.get("d1"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("-100.00").compareTo(taxHeadAmount(toUpdate.get("d2"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("-70.00").compareTo(taxHeadAmount(toUpdate.get("d3"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("50.00").compareTo(taxHeadAmount(toUpdate.get("d4"), CalculatorConstants.RL_ADHOC_PENALTY)));
        assertEquals(0, BigDecimal.ZERO.compareTo(taxHeadAmount(toUpdate.get("d4"), CalculatorConstants.RL_ADHOC_REBATE)));
        assertEquals(0, new BigDecimal("150.00").compareTo(toUpdate.get("d4").getMinimumAmountPayable()));
    }

    @Test
    void testCompletedDemandsAlreadyConsumingRebateAndPenaltyDoNotDoubleApplyOnLaterUpdates() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "0.00");
        d1.setIspaymentcompleted(true);
        d1.getDemandDetails().add(DemandDetail.builder().id("d1-reb").demandId("d1").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-100.00"))
                .collectionAmount(BigDecimal.ZERO).build());

        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "0.00");
        d2.setIspaymentcompleted(true);
        d2.getDemandDetails().add(DemandDetail.builder().id("d2-reb").demandId("d2").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-100.00"))
                .collectionAmount(BigDecimal.ZERO).build());

        Demand d3 = rentDemand("d3", 2026, 11, "100.00", "0.00");
        d3.getDemandDetails().add(DemandDetail.builder().id("d3-reb").demandId("d3").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-70.00"))
                .collectionAmount(BigDecimal.ZERO).build());

        Demand d4 = rentDemand("d4", 2026, 12, "100.00", "0.00");
        Demand d5 = rentDemand("d5", 2027, 1, "100.00", "0.00");

        List<Demand> existing = Arrays.asList(d1, d2, d3, d4, d5);
        stubBillingLookup(existing);

        Map<String, Demand> toUpdate = new LinkedHashMap<>();
        demandService.syncAdhocCharges(allotmentWithAdhoc(null, "270"), existing,
                new RequestInfo(), Collections.emptyList(), toUpdate, new LinkedHashMap<>());

        assertTrue(toUpdate.isEmpty());
        verifyNoInteractions(serviceRequestRepository);

        d3.setIspaymentcompleted(true);
        d4.setIspaymentcompleted(true);
        d4.getDemandDetails().add(DemandDetail.builder().id("d4-pen").demandId("d4").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_PENALTY).taxAmount(new BigDecimal("50.00"))
                .collectionAmount(new BigDecimal("50.00")).build());

        Map<String, Demand> afterFullPayment = new LinkedHashMap<>();
        demandService.syncAdhocCharges(allotmentWithAdhoc("50", "270"), existing,
                new RequestInfo(), Collections.emptyList(), afterFullPayment, new LinkedHashMap<>());

        assertTrue(afterFullPayment.isEmpty());
        verifyNoInteractions(serviceRequestRepository);
    }

    @Test
    void testNoUnpaidDemandsSucceedsSilentlyWhenRequestedAdhocAlreadySettledOnPaidDemands() {
        Demand d1 = rentDemand("d1", 2026, 9, "100.00", "0.00");
        d1.setIspaymentcompleted(true);
        d1.getDemandDetails().add(DemandDetail.builder().id("d1-reb").demandId("d1").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_REBATE).taxAmount(new BigDecimal("-100.00"))
                .collectionAmount(BigDecimal.ZERO).build());

        Demand d2 = rentDemand("d2", 2026, 10, "100.00", "100.00");
        d2.setIspaymentcompleted(true);
        d2.getDemandDetails().add(DemandDetail.builder().id("d2-pen").demandId("d2").tenantId(TENANT)
                .taxHeadMasterCode(CalculatorConstants.RL_ADHOC_PENALTY).taxAmount(new BigDecimal("50.00"))
                .collectionAmount(new BigDecimal("50.00")).build());

        List<Demand> paidOnly = Arrays.asList(d1, d2);
        assertDoesNotThrow(() -> demandService.syncAdhocCharges(allotmentWithAdhoc("50", "100"), paidOnly,
                new RequestInfo(), Collections.emptyList(), new LinkedHashMap<>(), new LinkedHashMap<>()));

        CustomException ex = assertThrows(CustomException.class, () ->
                demandService.syncAdhocCharges(allotmentWithAdhoc("50", "120"), paidOnly,
                        new RequestInfo(), Collections.emptyList(), new LinkedHashMap<>(), new LinkedHashMap<>()));
        assertEquals("NO_UNPAID_DEMAND_FOUND", ex.getCode());
    }
}
