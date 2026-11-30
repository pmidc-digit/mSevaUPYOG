package org.egov.wf.service;

import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.egov.wf.config.WorkflowConfig;
import org.egov.wf.producer.Producer;
import org.egov.wf.repository.AutoSkipStateRepository;
import org.egov.wf.web.models.AuditDetails;
import org.egov.wf.web.models.AutoSkipState;
import org.egov.wf.web.models.AutoSkipStateRequest;
import org.egov.wf.web.models.AutoSkipStateSearchCriteria;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class AutoSkipStateService {

    private final AutoSkipStateRepository repository;
    private final Producer producer;
    private final WorkflowConfig config;

    @Autowired
    public AutoSkipStateService(AutoSkipStateRepository repository,
                                Producer producer,
                                WorkflowConfig config) {
        this.repository = repository;
        this.producer = producer;
        this.config = config;
    }

    /**
     * Validates that no duplicate record exists for the same
     * tenantId + businessService + state combination, then enriches
     * audit details and UUID before pushing onto the save Kafka topic.
     * The egov-persister service picks it up and INSERTs into eg_wf_auto_skip_state.
     *
     * @param request The create request containing AutoSkipStates and RequestInfo
     * @return The enriched list of AutoSkipState objects
     * @throws CustomException if a record with the same tenantId + businessService + state already exists
     */
    public List<AutoSkipState> create(AutoSkipStateRequest request) {
        RequestInfo requestInfo = request.getRequestInfo();
        List<AutoSkipState> autoSkipStates = request.getAutoSkipStates();

        // ── Duplicate validation ─────────────────────────────────────────────
        List<String> duplicates = new ArrayList<>();
        autoSkipStates.forEach(autoSkipState -> {
            if (repository.existsByTenantBusinessServiceModuleAndState(
                    autoSkipState.getTenantId(),
                    autoSkipState.getBusinessService(),
                    autoSkipState.getModule(),
                    autoSkipState.getState())) {
                duplicates.add(String.format(
                        "[tenantId=%s, businessService=%s, state=%s, module=%s]",
                        autoSkipState.getTenantId(),
                        autoSkipState.getBusinessService(),
                        autoSkipState.getState(),
                        autoSkipState.getModule()));
            }
        });

        if (!duplicates.isEmpty()) {
            throw new CustomException(
                    "DUPLICATE_AUTO_SKIP_STATE",
                    "AutoSkipState record already exists for: " + String.join(", ", duplicates));
        }
        // ─────────────────────────────────────────────────────────────────────

        Long currentTime = System.currentTimeMillis();
        String createdBy = requestInfo.getUserInfo() != null
                ? requestInfo.getUserInfo().getUuid()
                : null;

        autoSkipStates.forEach(autoSkipState -> {
            // Generate a unique UUID for the new record
            autoSkipState.setId(UUID.randomUUID().toString());

            // Set full audit details for new record
            AuditDetails auditDetails = AuditDetails.builder()
                    .createdBy(createdBy)
                    .createdTime(currentTime)
                    .lastModifiedBy(createdBy)
                    .lastModifiedTime(currentTime)
                    .build();
            autoSkipState.setAuditDetails(auditDetails);
        });

        // Push to Kafka — persister will INSERT into eg_wf_auto_skip_state
        log.info("Pushing AutoSkipState create request to topic: {}", config.getSaveAutoSkipStateTopic());
        producer.push(config.getSaveAutoSkipStateTopic(), request);

        return autoSkipStates;
    }

    /**
     * Enriches lastModified audit fields, then pushes the request onto the
     * update Kafka topic. The egov-persister service picks it up and
     * UPDATEs eg_wf_auto_skip_state.
     *
     * @param request The update request containing AutoSkipStates and RequestInfo
     * @return The enriched list of AutoSkipState objects
     */
    public List<AutoSkipState> update(AutoSkipStateRequest request) {
        RequestInfo requestInfo = request.getRequestInfo();
        List<AutoSkipState> autoSkipStates = request.getAutoSkipStates();

        Long currentTime = System.currentTimeMillis();
        String modifiedBy = requestInfo.getUserInfo() != null
                ? requestInfo.getUserInfo().getUuid()
                : null;

        autoSkipStates.forEach(autoSkipState -> {
            // Preserve existing audit details; only refresh lastModified fields
            AuditDetails auditDetails = autoSkipState.getAuditDetails() != null
                    ? autoSkipState.getAuditDetails()
                    : AuditDetails.builder().build();
            auditDetails.setLastModifiedBy(modifiedBy);
            auditDetails.setLastModifiedTime(currentTime);
            autoSkipState.setAuditDetails(auditDetails);
        });

        // Push to Kafka — persister will UPDATE eg_wf_auto_skip_state
        log.info("Pushing AutoSkipState update request to topic: {}", config.getUpdateAutoSkipStateTopic());
        producer.push(config.getUpdateAutoSkipStateTopic(), request);

        return autoSkipStates;
    }

    /**
     * Searches AutoSkipState records using the provided search criteria.
     * Reads directly from the database (no Kafka involvement).
     *
     * @param criteria Criteria containing filters for all non-audit columns
     * @return Matching AutoSkipState records
     */
    public List<AutoSkipState> search(AutoSkipStateSearchCriteria criteria) {
        return repository.search(criteria);
    }
}
