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
import org.egov.gccalculation.service.GCCalculationServiceImpl;
import org.egov.gccalculation.util.CalculatorUtil;
import org.egov.gccalculation.util.NotificationUtil;
import org.egov.gccalculation.validator.BillGenerationValidator;
import org.egov.gccalculation.web.models.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.GenericMessage;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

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
}
