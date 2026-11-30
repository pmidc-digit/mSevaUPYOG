package org.egov.gccalculation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.*;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.gccalculation.config.GCCalculationConfiguration;
import org.egov.gccalculation.consumer.BillGenerationConsumer;
import org.egov.gccalculation.producer.GCCalculationProducer;
import org.egov.gccalculation.repository.BillGeneratorDao;
import org.egov.gccalculation.repository.GCCalculationDao;
import org.egov.gccalculation.repository.ServiceRequestRepository;
import org.egov.gccalculation.repository.builder.DemandQueryBuilder;
import org.egov.gccalculation.repository.builder.GCCalculatorQueryBuilder;
import org.egov.gccalculation.service.BillGeneratorService;
import org.egov.gccalculation.service.DemandService;
import org.egov.gccalculation.service.EnrichmentService;
import org.egov.gccalculation.service.EstimationService;
import org.egov.gccalculation.service.GCCalculationServiceImpl;
import org.egov.gccalculation.constants.GCCalculationConstant;
import org.egov.gccalculation.util.CalculatorUtil;
import org.egov.gccalculation.util.GCCalculationUtil;
import org.egov.gccalculation.util.NotificationUtil;
import org.egov.gccalculation.validator.BillGenerationValidator;
import org.egov.gccalculation.web.models.*;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.GenericMessage;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import net.minidev.json.JSONArray;
import net.minidev.json.JSONObject;

public class GcCalculatorFixesTest {

    @Test
    public void testQueryBuilderFixesAndParameterBindings() {
        GCCalculatorQueryBuilder qb = new GCCalculatorQueryBuilder();

        String countQuery = qb.getCountQuery();
        assertTrue(countQuery.contains("eg_gc_connection"));
        assertTrue(countQuery.contains("eg_gc_service"));

        List<Object> params = new ArrayList<>();
        String listSql = qb.getConnectionNumberList("pb.amritsar", "Non Metered", params, 0, 10, 1000L, 2000L);
        assertTrue(listSql.contains("eg_gc_connection"));
        assertFalse(listSql.contains("eg_ws_connection"));
        assertTrue(listSql.contains("businessservice = 'GC'"));
        assertFalse(listSql.contains("cconn."));
        assertTrue(listSql.contains("conn.frequency_of_garbage_collection"));

        List<Object> connParamsNoCode = new ArrayList<>();
        String connSqlNoCode = qb.getConnectionNumber("pb.amritsar", null, "Non Metered", connParamsNoCode, 1000L, 2000L);
        assertEquals(5, connParamsNoCode.size());
        assertFalse(connSqlNoCode.contains("conn.connectionno = ?"));

        List<Object> connParamsWithCode = new ArrayList<>();
        String connSqlWithCode = qb.getConnectionNumber("pb.amritsar", "GC-101", "Non Metered", connParamsWithCode, 1000L, 2000L);
        assertEquals(7, connParamsWithCode.size());
        assertTrue(connSqlWithCode.contains("conn.connectionno = ?"));

        List<Object> freqParams = new ArrayList<>();
        String freqSql = qb.getConnectionNumberList("pb.amritsar", "Non Metered", "ACTIVE", 1000L, 2000L, "Monthly", freqParams);
        assertTrue(freqSql.contains("d.businessservice = ? )"));
        assertFalse(freqSql.contains("))"));

        List<Object> existsParams = new ArrayList<>();
        String existsSql = qb.isConnectionDemandAvailableForBillingCycle("pb.amritsar", 1000L, 2000L, "GC-101", existsParams);
        assertTrue(existsSql.trim().endsWith("))"));
        assertEquals(5, existsParams.size());
        assertEquals(existsParams.size(), existsSql.chars().filter(c -> c == '?').count());

        List<Object> schedParams = new ArrayList<>();
        BillGenerationSearchCriteria criteria = BillGenerationSearchCriteria.builder()
                .tenantId("pb.amritsar")
                .locality("LOC1")
                .group("GRP1")
                .status("INITIATED")
                .batch("BLK1")
                .billingcycleStartdate(1000L)
                .billingcycleEnddate(2000L)
                .build();
        String schedSql = qb.searchBillGenerationSchedulerQuery(criteria, schedParams);
        assertTrue(schedSql.startsWith("SELECT egws.*"));
        assertTrue(schedSql.contains("egws.groups = ?"));
        assertTrue(schedSql.contains("egws.billingcyclestartdate >= ?"));
        assertTrue(schedSql.contains("egws.billingcycleenddate <= ?"));
        assertEquals(7, schedParams.size());
    }

    @Test
    public void testDemandQueryBuilderUsesGcAndParameterizedInClause() {
        DemandQueryBuilder dqb = new DemandQueryBuilder();
        List<Object> params = new ArrayList<>();
        Set<String> codes = new LinkedHashSet<>(Arrays.asList("GC-1", "GC-2"));

        String sql = dqb.getDemandQueryForConsumerCodes(codes, params, "pb.amritsar");
        assertTrue(sql.contains("dmd.businessservice='GC'"));
        assertTrue(sql.contains("dmd.consumercode IN (?, ?)"));
        assertEquals(4, params.size());
        assertEquals("pb.amritsar", params.get(0));
        assertEquals(Boolean.FALSE, params.get(1));
        assertTrue(params.contains("GC-1"));
        assertTrue(params.contains("GC-2"));
    }

    @Test
    public void testBillGenerationConsumerProcessesAllRecordsInBatch() {
        BillGenerationConsumer consumer = new BillGenerationConsumer();
        DemandService demandService = mock(DemandService.class);
        BillGeneratorDao billGeneratorDao = mock(BillGeneratorDao.class);
        ReflectionTestUtils.setField(consumer, "mapper", new ObjectMapper());
        ReflectionTestUtils.setField(consumer, "demandService", demandService);
        ReflectionTestUtils.setField(consumer, "billGeneratorDao", billGeneratorDao);

        BillScheduler scheduler1 = BillScheduler.builder().id("s1").locality("LOC1").tenantId("pb.amritsar").build();
        BillScheduler scheduler2 = BillScheduler.builder().id("s2").locality("LOC2").tenantId("pb.amritsar").build();
        BillGeneratorReq req1 = BillGeneratorReq.builder()
                .tenantId("pb.amritsar")
                .consumerCodes(new HashSet<>(Collections.singletonList("C1")))
                .billSchedular(scheduler1)
                .build();
        BillGeneratorReq req2 = BillGeneratorReq.builder()
                .tenantId("pb.amritsar")
                .consumerCodes(new HashSet<>(Collections.singletonList("C2")))
                .billSchedular(scheduler2)
                .build();

        List<Message<?>> records = Arrays.asList(new GenericMessage<>(req1), new GenericMessage<>(req2));
        consumer.listen(records);

        verify(demandService, times(2)).fetchBillSchedulerSingle(anySet(), eq("pb.amritsar"), any(), anyList(), anyString(), anyString());
    }

    @Test
    public void testBillGeneratorServiceAccumulatesAllGroupsWithoutOverwrite() {
        BillGeneratorService service = new BillGeneratorService();
        EnrichmentService enrichmentService = new EnrichmentService();
        BillGeneratorDao billGeneratorDao = mock(BillGeneratorDao.class);
        GCCalculationDao dao = mock(GCCalculationDao.class);
        BillGenerationValidator validator = mock(BillGenerationValidator.class);

        ReflectionTestUtils.setField(service, "enrichmentService", enrichmentService);
        ReflectionTestUtils.setField(service, "billGeneratorDao", billGeneratorDao);
        ReflectionTestUtils.setField(service, "waterCalculatorDao", dao);
        ReflectionTestUtils.setField(service, "billGenerationValidator", validator);

        when(validator.checkBillingCycleDates(any(), any())).thenReturn(false);

        BillScheduler scheduler = BillScheduler.builder()
                .tenantId("pb.patiala")
                .group(Arrays.asList("GRP-A", "GRP-B"))
                .isBatch(false)
                .build();
        BillGenerationReq req = BillGenerationReq.builder()
                .requestInfo(RequestInfo.builder().userInfo(User.builder().uuid("user-1").build()).build())
                .billScheduler(scheduler)
                .build();

        List<BillScheduler> saved = service.bulkbillgeneration(req);
        assertEquals(2, saved.size());
        assertEquals("GRP-A", saved.get(0).getGrup());
        assertEquals("GRP-B", saved.get(1).getGrup());
        assertNotEquals(saved.get(0).getId(), saved.get(1).getId());
    }

    @Test
    public void testNotificationUtilFixesAndFaultIsolation() {
        NotificationUtil util = new NotificationUtil();
        GCCalculationConfiguration cfg = new GCCalculationConfiguration();
        cfg.setIsLocalizationStateLevel(true);
        cfg.setLocalizationHost("http://loc");
        cfg.setLocalizationContextPath("/localization");
        cfg.setLocalizationSearchEndpoint("/messages/_search");
        cfg.setIsEmailEnabled(true);
        cfg.setEmailNotifyTopic("email-topic");
        GCCalculationProducer producer = mock(GCCalculationProducer.class);
        doThrow(new RuntimeException("kafka down")).when(producer).push(anyString(), any());

        ReflectionTestUtils.setField(util, "config", cfg);
        ReflectionTestUtils.setField(util, "producer", producer);

        RequestInfo reqInfo = RequestInfo.builder().msgId("123|hi_IN").build();
        String uri = util.getUri("pb.amritsar", reqInfo).toString();
        assertTrue(uri.contains("locale=hi_IN"));
        assertTrue(uri.contains("tenantId=pb"));

        assertNull(util.getMessageTemplate("MISSING_CODE", "{\"messages\":[]}"));

        String[] emailParts = util.extractEmailSubjectAndBody("<h2>Subject Line</h2><p>Body</p>");
        assertEquals("Subject Line", emailParts[0]);
        assertEquals("<p>Body</p>", emailParts[1]);

        String[] plainParts = util.extractEmailSubjectAndBody("No heading body");
        assertEquals("", plainParts[0]);
        assertEquals("No heading body", plainParts[1]);

        assertEquals("Hello", util.applyDynamicComments("Hello Additional Comments: {Additional Comments}", "   "));
        assertTrue(util.applyDynamicComments("Hello Remarks: {Remarks}", "Approved note").contains("Approved note"));

        Email invalidEmail = Email.builder().emailTo(new HashSet<>(Arrays.asList("bad-email", ""))).subject("S").body("B").isHTML(false).build();
        Email validEmail = Email.builder().emailTo(Collections.singleton("test@example.com")).subject("S").body("B").isHTML(false).build();
        assertDoesNotThrow(() -> util.sendEmail(Arrays.asList(
                new EmailRequest(reqInfo, invalidEmail),
                new EmailRequest(reqInfo, validEmail))));
        verify(producer, times(1)).push(eq("email-topic"), any());
    }

    @Test
    public void testApplyAdhocTaxCaseInsensitiveAndNullSafe() {
        GCCalculationServiceImpl calcService = new GCCalculationServiceImpl();
        DemandService demandService = mock(DemandService.class);
        ReflectionTestUtils.setField(calcService, "demandService", demandService);
        when(demandService.updateDemandForAdhocTax(any(), anyList(), anyString())).thenAnswer(inv -> inv.getArgument(1));

        AdhocTaxReq req = AdhocTaxReq.builder()
                .requestInfo(RequestInfo.builder().userInfo(User.builder().tenantId("pb.amritsar").build()).build())
                .businessService("gc")
                .consumerCode("GC-100")
                .adhocpenalty(null)
                .adhocrebate(new BigDecimal("50"))
                .build();

        calcService.applyAdhocTax(req);

        ArgumentCaptor<List<Calculation>> captor = ArgumentCaptor.forClass(List.class);
        verify(demandService).updateDemandForAdhocTax(any(), captor.capture(), eq("gc"));
        Calculation cal = captor.getValue().get(0);
        assertEquals(1, cal.getTaxHeadEstimates().size());
        assertEquals("GC_TIME_ADHOC_REBATE", cal.getTaxHeadEstimates().get(0).getTaxHeadCode());
        assertEquals(0, new BigDecimal("-50.00").compareTo(cal.getTaxHeadEstimates().get(0).getEstimateAmount()));
    }

    @Test
    public void testHybridFlatAndPlotSizeBilling() {
        EstimationService estimationService = new EstimationService();
        GCCalculationUtil calcUtil = mock(GCCalculationUtil.class);
        ReflectionTestUtils.setField(estimationService, "mapper", new ObjectMapper());
        ReflectionTestUtils.setField(estimationService, "wSCalculationUtil", calcUtil);

        // MDMS CalculationAttribute defaults to Flat, while GCBillingSlab configures PLOT_BASED for Residential and Flat for Commercial
        JSONArray calcAttrs = new JSONArray();
        JSONObject nonMeteredAttr = new JSONObject();
        nonMeteredAttr.put("name", "Non Metered");
        nonMeteredAttr.put("attribute", "Flat");
        calcAttrs.add(nonMeteredAttr);

        JSONArray slabList = new JSONArray();

        // Residential PLOT_BASED (Monthly, no effectiveFrom/effectiveTo -> always active)
        JSONObject resPlotMonthly = new JSONObject();
        resPlotMonthly.put("id", "res-plot-m");
        resPlotMonthly.put("buildingType", "RESIDENTIAL");
        resPlotMonthly.put("calculationAttribute", "PLOT_BASED");
        resPlotMonthly.put("connectionType", "Non Metered");
        resPlotMonthly.put("billingCycle", "Monthly");
        resPlotMonthly.put("minimumCharge", 0);
        JSONArray ranges = new JSONArray();
        JSONObject r1 = new JSONObject();
        r1.put("from", 0);
        r1.put("to", 100);
        r1.put("charge", 50);
        JSONObject r2 = new JSONObject();
        r2.put("from", 100);
        r2.put("to", 250);
        r2.put("charge", 100);
        ranges.add(r1);
        ranges.add(r2);
        resPlotMonthly.put("slabs", ranges);
        slabList.add(resPlotMonthly);

        // Commercial Flat (Quarterly)
        JSONObject commFlatQuarterly = new JSONObject();
        commFlatQuarterly.put("id", "comm-flat-q");
        commFlatQuarterly.put("buildingType", "NONRESIDENTIAL.COMMERCIAL");
        commFlatQuarterly.put("calculationAttribute", "Flat");
        commFlatQuarterly.put("connectionType", "Non Metered");
        commFlatQuarterly.put("billingCycle", "Quarterly");
        commFlatQuarterly.put("minimumCharge", 600);
        commFlatQuarterly.put("slabs", new JSONArray());
        slabList.add(commFlatQuarterly);

        Map<String, JSONArray> billingSlabMaster = new HashMap<>();
        billingSlabMaster.put(GCCalculationConstant.WC_BILLING_SLAB_MASTER, slabList);
        billingSlabMaster.put(GCCalculationConstant.CALCULATION_ATTRIBUTE_CONST, calcAttrs);

        // 1. Residential plot size 150 (with mid-cycle execution date -> still full cycle charge 100, no pro-rating)
        Property resProp = Property.builder().propertyId("P1").usageCategory("RESIDENTIAL").landArea(150.0).build();
        Unit resUnit = Unit.builder().id("U1").usageCategory("RESIDENTIAL").build();
        GarbageConnection resConn = new GarbageConnection();
        resConn.setConnectionNo("GC-RES-1");
        resConn.setUnitId("U1");
        resConn.setConnectionType("Non Metered");
        resConn.setFrequency_of_garbage_collection("Monthly");
        resConn.setConnectionExecutionDate(1500L);

        when(calcUtil.getProperty(any())).thenReturn(resProp);
        when(calcUtil.getUnitFromProperty(resConn, resProp)).thenReturn(resUnit);

        CalculationReq req = CalculationReq.builder().requestInfo(new RequestInfo()).taxPeriodFrom(1000L).taxPeriodTo(2000L).build();
        CalculationCriteria resCriteria = CalculationCriteria.builder().tenantId("pb.amritsar").from(1000L).to(2000L).build();
        ArrayList<String> slabIdsRes = new ArrayList<>();
        BigDecimal resCharge = estimationService.getWaterEstimationCharge(resConn, resCriteria, billingSlabMaster, slabIdsRes, req);
        assertEquals(0, new BigDecimal("100").compareTo(resCharge));
        assertEquals(Collections.singletonList("res-plot-m"), slabIdsRes);

        // 2. Boundary check: plot size exactly 100 matches first slab [0..100] -> 50
        resProp.setLandArea(100.0);
        ArrayList<String> slabIdsBoundary = new ArrayList<>();
        BigDecimal boundaryCharge = estimationService.getWaterEstimationCharge(resConn, resCriteria, billingSlabMaster, slabIdsBoundary, req);
        assertEquals(0, new BigDecimal("50").compareTo(boundaryCharge));

        // 3. Commercial connection in the SAME ULB still resolves Flat-Rate (600)
        Property commProp = Property.builder().propertyId("P2").usageCategory("NONRESIDENTIAL.COMMERCIAL").landArea(null).build();
        Unit commUnit = Unit.builder().id("U2").usageCategory("NONRESIDENTIAL.COMMERCIAL.RETAIL").build();
        GarbageConnection commConn = new GarbageConnection();
        commConn.setConnectionNo("GC-COMM-1");
        commConn.setUnitId("U2");
        commConn.setConnectionType("Non Metered");
        commConn.setFrequency_of_garbage_collection("Quarterly");

        when(calcUtil.getProperty(any())).thenReturn(commProp);
        when(calcUtil.getUnitFromProperty(commConn, commProp)).thenReturn(commUnit);

        ArrayList<String> slabIdsComm = new ArrayList<>();
        BigDecimal commCharge = estimationService.getWaterEstimationCharge(commConn, resCriteria, billingSlabMaster, slabIdsComm, req);
        assertEquals(0, new BigDecimal("600").compareTo(commCharge));
        assertEquals(Collections.singletonList("comm-flat-q"), slabIdsComm);

        // 4. Missing property.landArea on PLOT_BASED slab throws descriptive CustomException
        resProp.setLandArea(null);
        when(calcUtil.getProperty(any())).thenReturn(resProp);
        CustomException ex = assertThrows(CustomException.class,
                () -> estimationService.getWaterEstimationCharge(resConn, resCriteria, billingSlabMaster, new ArrayList<>(), req));
        assertEquals("PROPERTY_LAND_AREA_MISSING", ex.getCode());
    }
}
