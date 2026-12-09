package org.egov.swcalculation.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.*;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.egov.common.contract.request.RequestInfo;
import org.egov.swcalculation.config.KafkaConfigBatch;
import org.egov.swcalculation.config.KafkaConfiguration;
import org.egov.swcalculation.config.SWCalculationConfiguration;
import org.egov.swcalculation.constants.SWCalculationConstant;
import org.egov.swcalculation.producer.SWCalculationProducer;
import org.egov.swcalculation.util.SWCalculationUtil;
import org.egov.swcalculation.web.models.EmailRequest;
import org.egov.swcalculation.web.models.TenantDemandSummary;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.test.util.ReflectionTestUtils;

public class DemandSchedulerNotificationServiceTest {

    @Test
    public void testSendConsolidatedStartEmailDispatchesPerUlbOnly() {
        SWCalculationConfiguration configs = new SWCalculationConfiguration();
        configs.setIsMailEnabled(true);
        configs.setIsLocalizationStateLevel(true);
        configs.setEmailNotifTopic("org.egov.core.notification.email");
        configs.setMailRecipients("fallback@example.com");
        configs.setMailCcRecipients("cc@example.com");

        SWCalculationProducer producer = mock(SWCalculationProducer.class);
        SWCalculationUtil util = mock(SWCalculationUtil.class);

        DemandSchedulerNotificationService service = new DemandSchedulerNotificationService();
        ReflectionTestUtils.setField(service, "configs", configs);
        ReflectionTestUtils.setField(service, "swCalculationProducer", producer);
        ReflectionTestUtils.setField(service, "utils", util);

        String template = "<h2>Sewerage Demand Generation Scheduled - Summary Report ({triggerDate})</h2>"
                + "<div>Tenants:{totalTenants}|Conns:{totalConnections}|Rows:<table>{tenantRows}</table></div>";
        when(util.getLocalizationMessages(anyString(), any())).thenReturn("{}");
        when(util.getMessageTemplate(SWCalculationConstant.SW_DEMAND_GEN_START_EMAIL_TEMPLATE, "{}"))
                .thenReturn(template);
        when(util.getTenantEmailIds(eq(Collections.singleton("pb.bhikhi")), any()))
                .thenReturn(Collections.singleton("eo.npbhikhi@example.com"));
        when(util.getTenantEmailIds(eq(Collections.singleton("pb.patiala")), any()))
                .thenReturn(Collections.singleton("cmc_patiala@example.com"));

        List<TenantDemandSummary> summaries = Arrays.asList(
                TenantDemandSummary.builder()
                        .tenantId("pb.bhikhi").cityName("Bhikhi").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .taxPeriodFrom(1700000000000L).taxPeriodTo(1705000000000L)
                        .connectionCount(80).status("Scheduled").build(),
                TenantDemandSummary.builder()
                        .tenantId("pb.empty").cityName("Empty").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .connectionCount(0).status("No Eligible Connections").build(),
                TenantDemandSummary.builder()
                        .tenantId("pb.patiala").cityName("Patiala").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .taxPeriodFrom(1700000000000L).taxPeriodTo(1705000000000L)
                        .connectionCount(250).status("Scheduled").build()
        );

        service.sendConsolidatedStartEmail(summaries, new RequestInfo());

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(producer, times(2)).push(eq("org.egov.core.notification.email"), captor.capture());

        EmailRequest first = (EmailRequest) captor.getAllValues().get(0);
        assertEquals(Collections.singleton("eo.npbhikhi@example.com"), first.getEmail().getEmailTo());
        assertTrue(first.getEmail().getSubject().contains("Bhikhi (pb.bhikhi)"));
        assertTrue(first.getEmail().getBody().contains("pb.bhikhi"));
        assertFalse(first.getEmail().getBody().contains("pb.patiala"));
        assertTrue(first.getEmail().getBody().contains("Tenants:1|Conns:80"));

        EmailRequest second = (EmailRequest) captor.getAllValues().get(1);
        assertEquals(Collections.singleton("cmc_patiala@example.com"), second.getEmail().getEmailTo());
        assertTrue(second.getEmail().getSubject().contains("Patiala (pb.patiala)"));
        assertTrue(second.getEmail().getBody().contains("pb.patiala"));
        assertFalse(second.getEmail().getBody().contains("pb.bhikhi"));
        assertTrue(second.getEmail().getBody().contains("Tenants:1|Conns:250"));
    }

    @Test
    public void testKafkaConfigSettingsPreventRebalancingAndMatchSingleRecordListeners() {
        KafkaProperties kafkaProperties = new KafkaProperties();
        kafkaProperties.setBootstrapServers(Collections.singletonList("localhost:9092"));

        KafkaConfigBatch batchConfig = new KafkaConfigBatch();
        ReflectionTestUtils.setField(batchConfig, "kafkaProperties", kafkaProperties);
        ReflectionTestUtils.setField(batchConfig, "maxPollRecords", 1);
        ReflectionTestUtils.setField(batchConfig, "maxPollIntervalMs", 1800000);
        ReflectionTestUtils.setField(batchConfig, "sessionTimeoutMs", 60000);
        ReflectionTestUtils.setField(batchConfig, "heartbeatIntervalMs", 10000);

        Map<String, Object> batchProps = batchConfig.consumerConfigs();
        assertEquals(1, batchProps.get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG));
        assertEquals(1800000, batchProps.get(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG));
        assertEquals(60000, batchProps.get(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG));
        assertEquals(10000, batchProps.get(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG));
        assertEquals(1, batchProps.get(ConsumerConfig.FETCH_MIN_BYTES_CONFIG));
        assertTrue(batchConfig.kafkaListenerContainerFactory().isBatchListener());

        KafkaConfiguration singleConfig = new KafkaConfiguration();
        ReflectionTestUtils.setField(singleConfig, "kafkaProperties", kafkaProperties);
        ReflectionTestUtils.setField(singleConfig, "maxPollIntervalMs", 1800000);
        ReflectionTestUtils.setField(singleConfig, "sessionTimeoutMs", 60000);
        ReflectionTestUtils.setField(singleConfig, "heartbeatIntervalMs", 10000);

        Map<String, Object> singleProps = singleConfig.consumerConfigs();
        assertEquals(1800000, singleProps.get(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG));
        assertEquals(60000, singleProps.get(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG));
        assertEquals(10000, singleProps.get(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG));
        ConcurrentKafkaListenerContainerFactory<String, Object> singleFactory = singleConfig.kafkaListenerContainerFactory();
        assertTrue(Boolean.TRUE.equals(singleFactory.isBatchListener()));
    }
}
