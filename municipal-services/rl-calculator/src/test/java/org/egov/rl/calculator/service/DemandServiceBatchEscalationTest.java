package org.egov.rl.calculator.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.calculator.producer.Producer;
import org.egov.rl.calculator.repository.DemandRepository;
import org.egov.rl.calculator.repository.Repository;
import org.egov.rl.calculator.repository.ServiceRequestRepository;
import org.egov.rl.calculator.util.Configurations;
import org.egov.rl.calculator.util.PropertyUtil;
import org.egov.rl.calculator.util.RLConstants;
import org.egov.rl.calculator.web.models.AllotmentDetails;
import org.egov.rl.calculator.web.models.AllotmentRequest;
import org.egov.rl.calculator.web.models.AllotmentSearchResponse;
import org.egov.rl.calculator.web.models.RentRevision;
import org.egov.rl.calculator.web.models.demand.BillingPeriod;
import org.egov.rl.calculator.web.models.demand.Demand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DemandServiceBatchEscalationTest {

    private static final ZoneId IST = ZoneId.of(RLConstants.TIME_ZONE);

    private ObjectMapper mapper;
    private Repository repository;
    private DemandRepository demandRepository;
    private MasterDataService masterDataService;
    private SchedulerService schedulerService;
    private BatchDemanService batchDemanService;
    private Producer producer;
    private DemandService demandService;

    @BeforeEach
    void setUp() {
        mapper = new ObjectMapper();
        Configurations config = new Configurations();
        config.setRlServiceHost("http://localhost:8182");
        config.setRlSearchEndpoint("/rl-services/allotment/v1/_search");
        config.setUpdateAllotmentTopic("update-rl-allotment");

        repository = mock(Repository.class);
        demandRepository = mock(DemandRepository.class);
        masterDataService = mock(MasterDataService.class);
        schedulerService = mock(SchedulerService.class);
        batchDemanService = mock(BatchDemanService.class);
        producer = mock(Producer.class);

        RLAutoEscalationService autoEscalationService = new RLAutoEscalationService(
                mapper,
                mock(UserService.class),
                config,
                mock(ServiceRequestRepository.class),
                demandRepository,
                producer,
                mock(PropertyUtil.class));

        demandService = new DemandService();
        ReflectionTestUtils.setField(demandService, "config", config);
        ReflectionTestUtils.setField(demandService, "mapper", mapper);
        ReflectionTestUtils.setField(demandService, "serviceRequestRepository", repository);
        ReflectionTestUtils.setField(demandService, "demandRepository", demandRepository);
        ReflectionTestUtils.setField(demandService, "masterDataService", masterDataService);
        ReflectionTestUtils.setField(demandService, "schedulerService", schedulerService);
        ReflectionTestUtils.setField(demandService, "batchDemanService", batchDemanService);
        ReflectionTestUtils.setField(demandService, "calculationService", new CalculationService());
        ReflectionTestUtils.setField(demandService, "autoEscalationService", autoEscalationService);
    }

    private static long istStartOfDay(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(IST).toInstant().toEpochMilli();
    }

    private ObjectNode buildMonthlyAdditionalDetails(int incrementPeriodMonths, long lastBillingPeriodMillis) {
        ObjectNode root = mapper.createObjectNode();
        root.put("incrementPeriodMonths", incrementPeriodMonths);
        root.put("lastBillingPeriod", lastBillingPeriodMillis);
        ArrayNode propArray = mapper.createArrayNode();
        ObjectNode propNode = mapper.createObjectNode();
        propNode.put("feesPeriodCycle", "MONTHLY");
        propNode.put("baseRent", "2590.00");
        propArray.add(propNode);
        root.set("propertyDetails", propArray);
        return root;
    }

    @Test
    void testGenerateBillEscalatesDueRentBeforeGeneratingDemandAndPaginates() {
        when(masterDataService.getBillingPeriod(any(), eq("pb.jaitu"))).thenReturn(
                Collections.singletonList(BillingPeriod.builder().billingCycle("MONTHLY").active(true).build()));

        LocalDate today = LocalDate.now(IST);
        LocalDate cutoffDate = today.withDayOfMonth(1).minusDays(1);
        long cutoffMillis = cutoffDate.atStartOfDay(IST).toInstant().toEpochMilli();

        List<AllotmentDetails> page1 = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            AllotmentDetails item = AllotmentDetails.builder()
                    .id("id-" + i)
                    .applicationNumber("APP-" + i)
                    .propertyId("PROP-" + i)
                    .tenantId("pb.jaitu")
                    .additionalDetails(buildMonthlyAdditionalDetails(36, cutoffMillis))
                    .build();
            item.addRentRevisionsItem(RentRevision.builder()
                    .id("rev-" + i)
                    .revisedRent(new BigDecimal("1000.00"))
                    .revisionDate(istStartOfDay(2025, 1, 1))
                    .nextRevisionDate(istStartOfDay(2029, 1, 1))
                    .incrementPercentage(new BigDecimal("10.00"))
                    .active(true)
                    .build());
            page1.add(item);
        }

        AllotmentDetails target = AllotmentDetails.builder()
                .id("9f9b35a5-c270-4d3a-813e-25f54785e30f")
                .applicationNumber("APP-TARGET")
                .propertyId("PROP-TARGET")
                .tenantId("pb.jaitu")
                .additionalDetails(buildMonthlyAdditionalDetails(36, cutoffMillis))
                .build();
        target.addRentRevisionsItem(RentRevision.builder()
                .id("92d728af-f2e0-5ee1-bd26-7fbdbb1ad0fd")
                .revisedRent(new BigDecimal("2590.00"))
                .revisionDate(istStartOfDay(2023, 11, 20))
                .nextRevisionDate(istStartOfDay(2026, 11, 20))
                .incrementPercentage(new BigDecimal("15.00"))
                .active(true)
                .build());

        when(repository.fetchResult(argThat(sb -> sb != null && sb.toString().contains("offset=0")), any()))
                .thenReturn(AllotmentSearchResponse.builder().allotment(page1).build());
        when(repository.fetchResult(argThat(sb -> sb != null && sb.toString().contains("offset=200")), any()))
                .thenReturn(AllotmentSearchResponse.builder().allotment(Collections.singletonList(target)).build());
        when(demandRepository.getDemandsForConsumer(eq("pb.jaitu"), anyString())).thenReturn(Collections.emptyList());

        when(schedulerService.billGenerateByCycle(anyLong(), anyLong(), anyLong(), any(AllotmentDetails.class), any(), eq("MONTHLY")))
                .thenAnswer(inv -> {
                    AllotmentDetails billedAllotment = inv.getArgument(3);
                    long startDay = inv.getArgument(0);
                    long endDay = inv.getArgument(1);
                    return Demand.builder()
                            .consumerCode(billedAllotment.getApplicationNumber())
                            .taxPeriodFrom(startDay)
                            .taxPeriodTo(endDay)
                            .minimumAmountPayable(billedAllotment.getRentRevisions().get(billedAllotment.getRentRevisions().size() - 1).getRevisedRent())
                            .status(Demand.DemandStatusEnum.ACTIVE)
                            .build();
                });

        demandService.processTenantBatchDemand("pb.jaitu", new RequestInfo(), null, null);

        ArgumentCaptor<AllotmentRequest> escalationCaptor = ArgumentCaptor.forClass(AllotmentRequest.class);
        verify(producer, times(1)).push(eq("update-rl-allotment"), escalationCaptor.capture());
        assertEquals("APP-TARGET", escalationCaptor.getValue().getAllotment().get(0).getApplicationNumber());
        assertEquals(new BigDecimal("2978.50"),
                escalationCaptor.getValue().getAllotment().get(0).getRentRevisions().get(1).getRevisedRent());

        ArgumentCaptor<AllotmentDetails> billedCaptor = ArgumentCaptor.forClass(AllotmentDetails.class);
        verify(schedulerService, times(201)).billGenerateByCycle(anyLong(), anyLong(), anyLong(), billedCaptor.capture(), any(), eq("MONTHLY"));
        AllotmentDetails billedTarget = billedCaptor.getAllValues().stream()
                .filter(a -> "APP-TARGET".equals(a.getApplicationNumber()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        assertEquals(2, billedTarget.getRentRevisions().size());
        assertEquals(0, new BigDecimal("2978.50").compareTo(billedTarget.getRentRevisions().get(1).getRevisedRent()));

        verify(batchDemanService, times(2)).batchRun(anyList(), eq(10), any());
    }

    @Test
    void testKafkaFailureDuringEscalationDoesNotAbortOrUseUnpersistedRent() {
        when(masterDataService.getBillingPeriod(any(), eq("pb.jaitu"))).thenReturn(
                Collections.singletonList(BillingPeriod.builder().billingCycle("MONTHLY").active(true).build()));

        LocalDate today = LocalDate.now(IST);
        long cutoffMillis = today.withDayOfMonth(1).minusDays(1).atStartOfDay(IST).toInstant().toEpochMilli();

        AllotmentDetails target = AllotmentDetails.builder()
                .id("9f9b35a5-c270-4d3a-813e-25f54785e30f")
                .applicationNumber("APP-TARGET")
                .propertyId("PROP-TARGET")
                .tenantId("pb.jaitu")
                .additionalDetails(buildMonthlyAdditionalDetails(36, cutoffMillis))
                .build();
        target.addRentRevisionsItem(RentRevision.builder()
                .id("92d728af-f2e0-5ee1-bd26-7fbdbb1ad0fd")
                .revisedRent(new BigDecimal("2590.00"))
                .revisionDate(istStartOfDay(2023, 11, 20))
                .nextRevisionDate(istStartOfDay(2026, 11, 20))
                .incrementPercentage(new BigDecimal("15.00"))
                .active(true)
                .build());

        when(repository.fetchResult(any(), any()))
                .thenReturn(AllotmentSearchResponse.builder().allotment(Collections.singletonList(target)).build());
        when(demandRepository.getDemandsForConsumer(eq("pb.jaitu"), eq("APP-TARGET"))).thenReturn(Collections.emptyList());
        doThrow(new RuntimeException("Kafka down")).when(producer).push(eq("update-rl-allotment"), any(AllotmentRequest.class));

        when(schedulerService.billGenerateByCycle(anyLong(), anyLong(), anyLong(), any(AllotmentDetails.class), any(), eq("MONTHLY")))
                .thenAnswer(inv -> Demand.builder()
                        .consumerCode("APP-TARGET")
                        .taxPeriodFrom(inv.getArgument(0))
                        .taxPeriodTo(inv.getArgument(1))
                        .status(Demand.DemandStatusEnum.ACTIVE)
                        .build());

        demandService.processTenantBatchDemand("pb.jaitu", new RequestInfo(), "APP-TARGET", null);

        ArgumentCaptor<AllotmentDetails> billedCaptor = ArgumentCaptor.forClass(AllotmentDetails.class);
        verify(schedulerService, times(1)).billGenerateByCycle(anyLong(), anyLong(), anyLong(), billedCaptor.capture(), any(), eq("MONTHLY"));
        AllotmentDetails billed = billedCaptor.getValue();
        assertEquals(1, billed.getRentRevisions().size());
        assertEquals(0, new BigDecimal("2590.00").compareTo(billed.getRentRevisions().get(0).getRevisedRent()));
        assertTrue(Boolean.TRUE.equals(billed.getRentRevisions().get(0).getActive()));
    }
}
