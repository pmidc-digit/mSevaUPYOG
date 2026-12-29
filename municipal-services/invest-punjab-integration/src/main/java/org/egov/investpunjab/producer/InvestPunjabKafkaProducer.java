package org.egov.investpunjab.producer;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.investpunjab.config.InvestPunjabConfiguration;
import org.egov.investpunjab.models.InvestPunjabEventResult;
import org.egov.tracer.kafka.CustomKafkaTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class InvestPunjabKafkaProducer {

    private final CustomKafkaTemplate<String, Object> kafkaTemplate;
    private final InvestPunjabConfiguration config;

    @Autowired
    public InvestPunjabKafkaProducer(CustomKafkaTemplate<String, Object> kafkaTemplate,
                                     InvestPunjabConfiguration config) {
        this.kafkaTemplate = kafkaTemplate;
        this.config = config;
    }

    public void push(String topic, Object value) {
        if (StringUtils.isBlank(topic)) {
            log.warn("Kafka push skipped: Topic is null or blank.");
            return;
        }
        log.info("Pushing message to Kafka topic: {}", topic);
        kafkaTemplate.send(topic, value);
    }

    public void push(String topic, String key, Object value) {
        if (StringUtils.isBlank(topic)) {
            log.warn("Kafka push skipped: Topic is null or blank.");
            return;
        }
        log.info("Pushing message to Kafka topic: {} with key: {}", topic, key);
        kafkaTemplate.send(topic, key, value);
    }

    /**
     * Publishes a success event to the configured success topic.
     * Can be consumed by downstream dashboard / persister services.
     */
    public void pushSuccessEvent(InvestPunjabEventResult event) {
        String topic = config.getKafkaTopicsStatusSuccess();
        if (StringUtils.isNotBlank(topic)) {
            String key = (event != null && StringUtils.isNotBlank(event.getIPin())) ? event.getIPin() : null;
            push(topic, key, event);
            log.info("Published SUCCESS event to topic: {} for iPin: {}", topic, event != null ? event.getIPin() : "unknown");
        }
    }

    /**
     * Publishes a failure/error event to the configured error topic.
     * Can be consumed for alerting, retry pipelines, or error dashboard metrics.
     */
    public void pushErrorEvent(InvestPunjabEventResult event) {
        String topic = config.getKafkaTopicsStatusError();
        if (StringUtils.isNotBlank(topic)) {
            String key = (event != null && StringUtils.isNotBlank(event.getIPin())) ? event.getIPin() : null;
            push(topic, key, event);
            log.warn("Published ERROR event to topic: {} for iPin: {}", topic, event != null ? event.getIPin() : "unknown");
        }
    }

    /**
     * Publishes the normalized status update payload + raw API response to the egov-persister Kafka topic
     * so all 21 fields + businessservice + response + audit columns are upserted into eg_invest_punjab_status.
     */
    public void pushPersistEvent(org.egov.investpunjab.models.InvestPunjabStatusUpdateRequest request, String rawResponse) {
        String topic = config.getKafkaTopicsStatusPersist();
        if (StringUtils.isBlank(topic) || request == null || request.getPayload() == null) {
            return;
        }
        org.egov.investpunjab.models.InvestPunjabStatusUpdatePayload p = request.getPayload();
        long now = System.currentTimeMillis();
        String auditUser = StringUtils.isNotBlank(request.getAuditBy()) ? request.getAuditBy().trim() : "invest-punjab-integration";

        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", java.util.UUID.randomUUID().toString());
        row.put("businessservice", StringUtils.isNotBlank(request.getServiceType()) ? request.getServiceType() : "UNKNOWN");
        row.put("tenantid", StringUtils.isNotBlank(request.getTenantId()) ? request.getTenantId() : "pb");
        row.put("iPin", p.getIPin());
        row.put("AppId", p.getAppId());
        row.put("statusId", p.getStatusId());
        row.put("statusDesc", p.getStatusDesc());
        row.put("comments", p.getComments());
        row.put("senderName", p.getSenderName());
        row.put("senderDesignation", p.getSenderDesignation());
        row.put("receiverName", p.getReceiverName());
        row.put("receiverDesignation", p.getReceiverDesignation());
        row.put("clearanceIssuedOn", p.getClearanceIssuedOn());
        row.put("clearanceExpiredOn", p.getClearanceExpiredOn());
        row.put("licenseNo", p.getLicenseNo());
        row.put("clearanceFile", p.getClearanceFile());
        row.put("statusDate", p.getStatusDate());
        row.put("integrationSource", p.getIntegrationSource());
        row.put("deemedApproval", p.getDeemedApproval());
        row.put("intAppId", p.getIntAppId());
        row.put("processDays", p.getProcessDays());
        row.put("appActionLogId", p.getAppActionLogId());
        row.put("actionSlno", p.getActionSlno());
        row.put("totalActionsOnApplication", p.getTotalActionsOnApplication());
        row.put("response", rawResponse);
        row.put("createdby", auditUser);
        row.put("lastmodifiedby", auditUser);
        row.put("createdtime", now);
        row.put("lastmodifiedtime", now);

        java.util.Map<String, Object> wrapper = new java.util.HashMap<>();
        wrapper.put("InvestPunjabStatus", java.util.Collections.singletonList(row));

        String key = StringUtils.isNotBlank(p.getIPin()) ? p.getIPin() : null;
        push(topic, key, wrapper);
        log.info("Published PERSIST event to topic: {} for businessservice: {}, iPin: {}, AppId: {}",
                topic, row.get("businessservice"), p.getIPin(), p.getAppId());
    }
}
