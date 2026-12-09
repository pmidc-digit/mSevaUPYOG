package org.egov.wscalculation.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.*;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.egov.common.contract.request.RequestInfo;
import org.egov.wscalculation.config.KafkaConfigBatch;
import org.egov.wscalculation.config.KafkaConfiguration;
import org.egov.wscalculation.config.WSCalculationConfiguration;
import org.egov.wscalculation.constants.WSCalculationConstant;
import org.egov.wscalculation.producer.WSCalculationProducer;
import org.egov.wscalculation.util.NotificationUtil;
import org.egov.wscalculation.web.models.EmailRequest;
import org.egov.wscalculation.web.models.TenantDemandSummary;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.test.util.ReflectionTestUtils;

public class DemandSchedulerNotificationServiceTest {

    @Test
    public void testSendStartEmailsSendsSeparatePerUlbNoticesForQueuedTenantsOnly() {
        WSCalculationConfiguration configs = new WSCalculationConfiguration();
        configs.setIsEmailEnabled(true);
        configs.setIsLocalizationStateLevel(true);
        configs.setEmailNotifyTopic("org.egov.core.notification.email");
        configs.setMailRecipients("fallback@example.com");
        configs.setMailCcRecipients("cc@example.com");

        WSCalculationProducer producer = mock(WSCalculationProducer.class);
        NotificationUtil notificationUtil = mock(NotificationUtil.class);

        DemandSchedulerNotificationService service = new DemandSchedulerNotificationService();
        ReflectionTestUtils.setField(service, "configs", configs);
        ReflectionTestUtils.setField(service, "wsCalculationProducer", producer);
        ReflectionTestUtils.setField(service, "notificationUtil", notificationUtil);

        String template = "<h2>Water Demand Generation Scheduled - {triggerDate}</h2>"
                + "<div>Tenants:{totalTenants}|Conns:{totalConnections}|Rows:<table>{tenantRows}</table></div>";
        when(notificationUtil.getLocalizationMessages(anyString(), any())).thenReturn("{}");
        when(notificationUtil.getMessageTemplate(WSCalculationConstant.WS_DEMAND_GEN_START_EMAIL_TEMPLATE, "{}"))
                .thenReturn(template);
        when(notificationUtil.getTenantEmailIds(eq(Collections.singleton("pb.amritsar")), any()))
                .thenReturn(Collections.singleton("eo.amritsar@example.com"));
        when(notificationUtil.getTenantEmailIds(eq(Collections.singleton("pb.patiala")), any()))
                .thenReturn(Collections.singleton("cmc.patiala@example.com"));

        List<TenantDemandSummary> summaries = Arrays.asList(
                TenantDemandSummary.builder()
                        .tenantId("pb.amritsar").cityName("Amritsar").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .taxPeriodFrom(1700000000000L).taxPeriodTo(1705000000000L)
                        .connectionCount(120).status("Scheduled").build(),
                TenantDemandSummary.builder()
                        .tenantId("pb.bhikhi").cityName("Bhikhi").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .connectionCount(0).status("No Eligible Connections").build(),
                TenantDemandSummary.builder()
                        .tenantId("pb.already").cityName("Already").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .connectionCount(15).status("Already Executed").build(),
                TenantDemandSummary.builder()
                        .tenantId("pb.patiala").cityName("Patiala").billingCycle("01-Oct-2026 to 31-Dec-2026")
                        .taxPeriodFrom(1700000000000L).taxPeriodTo(1705000000000L)
                        .connectionCount(45).status("Scheduled").build()
        );

        service.sendStartEmails(summaries, new RequestInfo());

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(producer, times(2)).push(eq("org.egov.core.notification.email"), captor.capture());

        EmailRequest first = (EmailRequest) captor.getAllValues().get(0);
        assertEquals(Collections.singleton("eo.amritsar@example.com"), first.getEmail().getEmailTo());
        assertTrue(first.getEmail().getSubject().contains("Amritsar (pb.amritsar)"));
        assertTrue(first.getEmail().getBody().contains("pb.amritsar"));
        assertFalse(first.getEmail().getBody().contains("pb.patiala"));
        assertFalse(first.getEmail().getBody().contains("pb.bhikhi"));
        assertTrue(first.getEmail().getBody().contains("Tenants:1|Conns:120"));

        EmailRequest second = (EmailRequest) captor.getAllValues().get(1);
        assertEquals(Collections.singleton("cmc.patiala@example.com"), second.getEmail().getEmailTo());
        assertTrue(second.getEmail().getSubject().contains("Patiala (pb.patiala)"));
        assertTrue(second.getEmail().getBody().contains("pb.patiala"));
        assertFalse(second.getEmail().getBody().contains("pb.amritsar"));
        assertTrue(second.getEmail().getBody().contains("Tenants:1|Conns:45"));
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
