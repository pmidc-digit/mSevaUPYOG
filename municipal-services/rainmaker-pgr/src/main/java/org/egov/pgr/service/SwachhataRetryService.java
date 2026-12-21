package org.egov.pgr.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.egov.common.contract.request.RequestInfo;
import org.egov.pgr.consumer.SwachhataIntegration;
import org.egov.pgr.contract.ServiceReqSearchCriteria;
import org.egov.pgr.contract.ServiceRequest;
import org.egov.pgr.contract.ServiceResponse;
import org.egov.pgr.repository.SwachhataRetryRepository;
import org.egov.pgr.utils.PGRConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;

/**
 * SwachhataRetryService handles:
 * 1. Reprocessing failed POST/UPDATE records from Kafka topic "swachhata-failed-records".
 * 2. Retrying specific serviceRequestIds for Swachhata post-complaint.
 * 3. Checking topic lag / message count on "swachhata-failed-records".
 * 4. Retrying pending DB records where swachhata_complaint_id is NULL.
 */
@Service
@Slf4j
public class SwachhataRetryService {

    @Autowired
    private SwachhataIntegration swachhataIntegration;

    @Autowired
    private GrievanceService grievanceService;

    @Autowired
    private SwachhataRetryRepository swachhataRetryRepository;

    @Value("${kafka.config.bootstrap_server_config:localhost:9092}")
    private String bootstrapServers;

    @Value("${kafka.topic.store.swachhata.failed.topic:swachhata-failed-records}")
    private String failedSwachhataTopic;

    private final ObjectMapper mapper = new ObjectMapper();

    @SuppressWarnings("unchecked")
    public Map<String, Object> processFailedTopicRecords(
            RequestInfo requestInfo, Integer limit, Boolean fromBeginning) {

        int maxToProcess = (limit != null && limit > 0 && limit <= 500) ? limit : 100;
        List<Map<String, Object>> results = new ArrayList<>();
        int successCount = 0;
        int failedCount = 0;
        long totalMessagesInTopic = 0;

        Properties props = buildConsumerProps();
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, maxToProcess);

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            List<PartitionInfo> partitionInfos = consumer.partitionsFor(failedSwachhataTopic);
            if (partitionInfos == null || partitionInfos.isEmpty()) {
                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("topic", failedSwachhataTopic);
                summary.put("status", "TOPIC_NOT_FOUND_OR_EMPTY");
                summary.put("totalMessages", 0);
                summary.put("processedCount", 0);
                summary.put("results", results);
                return summary;
            }

            List<TopicPartition> partitions = toTopicPartitions(partitionInfos);
            consumer.assign(partitions);
            totalMessagesInTopic = countMessages(consumer, partitions);

            if (Boolean.TRUE.equals(fromBeginning)) {
                consumer.seekToBeginning(partitions);
            }

            int processed = 0;
            while (processed < maxToProcess) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(3000));
                if (records == null || records.isEmpty()) {
                    break;
                }

                for (ConsumerRecord<String, String> record : records) {
                    if (processed >= maxToProcess) {
                        break;
                    }
                    Map<String, Object> entryResult = new LinkedHashMap<>();
                    entryResult.put("partition", record.partition());
                    entryResult.put("offset", record.offset());

                    try {
                        Map<String, Object> payload = mapper.readValue(record.value(), Map.class);
                        Object serviceReqObj = payload.get("serviceRequest");
                        if (serviceReqObj == null) {
                            entryResult.put("status", "SKIPPED_NO_SERVICE_REQUEST");
                            results.add(entryResult);
                            processed++;
                            continue;
                        }

                        ServiceRequest serviceReq = mapper.convertValue(serviceReqObj, ServiceRequest.class);
                        if (requestInfo != null) {
                            serviceReq.setRequestInfo(requestInfo);
                        }

                        String operation = payload.get("operation") != null
                                ? String.valueOf(payload.get("operation")) : SwachhataIntegration.OPERATION_POST;
                        entryResult.put("operation", operation);

                        Map<String, Object> outcome = SwachhataIntegration.OPERATION_UPDATE.equalsIgnoreCase(operation)
                                ? swachhataIntegration.processStatusUpdate(serviceReq)
                                : swachhataIntegration.processPostComplaint(serviceReq);

                        entryResult.putAll(outcome);
                        String outcomeStatus = String.valueOf(outcome.get("status"));
                        if ("SUCCESS".equals(outcomeStatus)) {
                            successCount++;
                        } else if ("FAILED".equals(outcomeStatus)) {
                            failedCount++;
                        }
                    } catch (Exception ex) {
                        log.error("Error reprocessing Swachhata failed topic offset {}: {}",
                                record.offset(), ex.getMessage(), ex);
                        entryResult.put("status", "ERROR");
                        entryResult.put("error", ex.getMessage());
                        failedCount++;
                    }

                    results.add(entryResult);
                    processed++;
                }
                consumer.commitSync();
            }
        } catch (Exception e) {
            log.error("Exception in Swachhata processFailedTopicRecords: {}", e.getMessage(), e);
            Map<String, Object> errSummary = new LinkedHashMap<>();
            errSummary.put("topic", failedSwachhataTopic);
            errSummary.put("error", e.getMessage());
            return errSummary;
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("topic", failedSwachhataTopic);
        summary.put("totalMessagesInTopic", totalMessagesInTopic);
        summary.put("processedCount", results.size());
        summary.put("successCount", successCount);
        summary.put("failedCount", failedCount);
        summary.put("results", results);
        return summary;
    }

    public Map<String, Object> retryByServiceRequestIds(RequestInfo requestInfo, List<String> serviceRequestIds) {
        List<Map<String, Object>> results = new ArrayList<>();
        int successCount = 0;
        int failedCount = 0;

        if (serviceRequestIds == null || serviceRequestIds.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("totalRequested", 0);
            empty.put("successCount", 0);
            empty.put("failedCount", 0);
            empty.put("results", results);
            return empty;
        }

        for (String rawId : serviceRequestIds) {
            if (StringUtils.isBlank(rawId)) {
                continue;
            }
            String serviceRequestId = rawId.trim();
            Map<String, Object> entryResult = new LinkedHashMap<>();
            entryResult.put("serviceRequestId", serviceRequestId);

            try {
                Map<String, Object> dbSummary = swachhataRetryRepository.findServiceRequestSummary(serviceRequestId);
                String dbTenantId = (dbSummary != null && dbSummary.get("tenantid") != null)
                        ? String.valueOf(dbSummary.get("tenantid")).trim() : "pb";

                if (PGRConstants.TEST_TENANT.equalsIgnoreCase(dbTenantId)) {
                    entryResult.put("tenantId", dbTenantId);
                    entryResult.put("status", "SKIPPED_TEST_TENANT");
                    results.add(entryResult);
                    continue;
                }

                Map<String, Object> outcome = fetchAndPostById(requestInfo, serviceRequestId, dbTenantId);
                entryResult.putAll(outcome);
                if ("SUCCESS".equals(outcome.get("status"))) {
                    successCount++;
                } else if ("FAILED".equals(outcome.get("status"))) {
                    failedCount++;
                }
            } catch (Exception ex) {
                log.error("Error retrying Swachhata post for [{}]: {}", serviceRequestId, ex.getMessage(), ex);
                entryResult.put("status", "ERROR");
                entryResult.put("error", ex.getMessage());
                failedCount++;
            }
            results.add(entryResult);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRequested", serviceRequestIds.size());
        summary.put("successCount", successCount);
        summary.put("failedCount", failedCount);
        summary.put("results", results);
        return summary;
    }

    public Map<String, Object> retryPendingFromDb(
            RequestInfo requestInfo, String tenantId, Long fromDate, Integer limit, Integer offset) {

        List<Map<String, Object>> pendingRows = swachhataRetryRepository
                .fetchPendingSwachhataServiceRequests(null, tenantId, fromDate, limit, offset);

        List<Map<String, Object>> results = new ArrayList<>();
        int successCount = 0;
        int failedCount = 0;

        for (Map<String, Object> row : pendingRows) {
            String serviceRequestId = String.valueOf(row.get("servicerequestid"));
            String rowTenantId = String.valueOf(row.get("tenantid"));
            Map<String, Object> entryResult = new LinkedHashMap<>();
            entryResult.put("serviceRequestId", serviceRequestId);
            entryResult.put("tenantId", rowTenantId);

            try {
                Map<String, Object> outcome = fetchAndPostById(requestInfo, serviceRequestId, rowTenantId);
                entryResult.putAll(outcome);
                if ("SUCCESS".equals(outcome.get("status"))) {
                    successCount++;
                } else if ("FAILED".equals(outcome.get("status"))) {
                    failedCount++;
                }
            } catch (Exception ex) {
                log.error("Error in retryPendingFromDb for [{}]: {}", serviceRequestId, ex.getMessage(), ex);
                entryResult.put("status", "ERROR");
                entryResult.put("error", ex.getMessage());
                failedCount++;
            }
            results.add(entryResult);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalFound", pendingRows.size());
        summary.put("successCount", successCount);
        summary.put("failedCount", failedCount);
        summary.put("results", results);
        return summary;
    }

    public Map<String, Object> getFailedTopicStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("topic", failedSwachhataTopic);
        Properties props = buildConsumerProps();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            List<PartitionInfo> partitionInfos = consumer.partitionsFor(failedSwachhataTopic);
            if (partitionInfos == null || partitionInfos.isEmpty()) {
                status.put("status", "TOPIC_NOT_FOUND_OR_EMPTY");
                status.put("totalMessages", 0);
                return status;
            }
            List<TopicPartition> partitions = toTopicPartitions(partitionInfos);
            consumer.assign(partitions);
            status.put("status", "ACTIVE");
            status.put("partitionCount", partitions.size());
            status.put("totalMessages", countMessages(consumer, partitions));
        } catch (Exception e) {
            log.error("Error inspecting Swachhata failed topic: {}", e.getMessage(), e);
            status.put("status", "ERROR");
            status.put("error", e.getMessage());
        }
        return status;
    }

    private Map<String, Object> fetchAndPostById(RequestInfo requestInfo, String serviceRequestId, String tenantId) {
        RequestInfo effectiveReqInfo = requestInfo != null ? requestInfo : new RequestInfo();
        ServiceReqSearchCriteria criteria = ServiceReqSearchCriteria.builder()
                .serviceRequestId(Collections.singletonList(serviceRequestId))
                .tenantId(tenantId)
                .active(true)
                .build();

        Object searchObj = grievanceService.getServiceRequestDetailsForPlainSearch(effectiveReqInfo, criteria);
        ServiceResponse serviceResponse = mapper.convertValue(searchObj, ServiceResponse.class);

        if (serviceResponse == null || serviceResponse.getServices() == null || serviceResponse.getServices().isEmpty()) {
            Map<String, Object> notFound = new LinkedHashMap<>();
            notFound.put("status", "NOT_FOUND_IN_SEARCH");
            return notFound;
        }

        ServiceRequest srReq = ServiceRequest.builder()
                .requestInfo(effectiveReqInfo)
                .services(Collections.singletonList(serviceResponse.getServices().get(0)))
                .actionInfo(serviceResponse.getActionHistory() != null
                        && !serviceResponse.getActionHistory().isEmpty()
                        ? serviceResponse.getActionHistory().get(0).getActions()
                        : Collections.emptyList())
                .build();

        return swachhataIntegration.processPostComplaint(srReq);
    }

    private Properties buildConsumerProps() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "rainmaker-pgr-swachhata-failed-retry-processor");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        return props;
    }

    private List<TopicPartition> toTopicPartitions(List<PartitionInfo> partitionInfos) {
        List<TopicPartition> partitions = new ArrayList<>();
        for (PartitionInfo pi : partitionInfos) {
            partitions.add(new TopicPartition(pi.topic(), pi.partition()));
        }
        return partitions;
    }

    private long countMessages(KafkaConsumer<String, String> consumer, List<TopicPartition> partitions) {
        Map<TopicPartition, Long> endOffsets = consumer.endOffsets(partitions);
        Map<TopicPartition, Long> beginningOffsets = consumer.beginningOffsets(partitions);
        long total = 0;
        for (TopicPartition tp : partitions) {
            long start = beginningOffsets.getOrDefault(tp, 0L);
            long end = endOffsets.getOrDefault(tp, 0L);
            total += Math.max(0, end - start);
        }
        return total;
    }
}
