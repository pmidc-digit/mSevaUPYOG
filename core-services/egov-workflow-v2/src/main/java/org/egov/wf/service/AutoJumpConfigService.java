package org.egov.wf.service;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.egov.wf.repository.AutoJumpConfigRepository;
import org.egov.wf.web.models.AuditDetails;
import org.egov.wf.web.models.AutoJumpConfig;
import org.egov.wf.web.models.AutoJumpConfigRequest;
import org.egov.wf.web.models.AutoJumpConfigSearchCriteria;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class AutoJumpConfigService {

    private final AutoJumpConfigRepository repository;

    public List<AutoJumpConfig> create(AutoJumpConfigRequest request) {
        RequestInfo requestInfo = request.getRequestInfo();
        String uuid = requestInfo.getUserInfo().getUuid();
        long now = System.currentTimeMillis();

        for (AutoJumpConfig config : request.getAutoJumpConfigs()) {
            // Check unique constraint before pushing to Kafka
            validateDuplicate(config, null);

            config.setId(UUID.randomUUID().toString());
            if (config.getIsActive() == null) {
                config.setIsActive(Boolean.TRUE);
            }

            AuditDetails auditDetails = AuditDetails.builder()
                    .createdBy(uuid)
                    .createdTime(now)
                    .lastModifiedBy(uuid)
                    .lastModifiedTime(now)
                    .build();
            config.setAuditDetails(auditDetails);
        }

        repository.save(request);
        return request.getAutoJumpConfigs();
    }

    public List<AutoJumpConfig> update(AutoJumpConfigRequest request) {
        RequestInfo requestInfo = request.getRequestInfo();
        String uuid = requestInfo.getUserInfo().getUuid();
        long now = System.currentTimeMillis();

        for (AutoJumpConfig config : request.getAutoJumpConfigs()) {
            if (config.getId() == null || config.getId().trim().isEmpty()) {
                throw new CustomException("INVALID_ID", "Id is mandatory for update");
            }

            AutoJumpConfigSearchCriteria searchCriteria = AutoJumpConfigSearchCriteria.builder()
                    .ids(Collections.singletonList(config.getId()))
                    .tenantId(config.getTenantId())
                    .build();

            List<AutoJumpConfig> existingList = repository.search(searchCriteria);
            if (CollectionUtils.isEmpty(existingList)) {
                throw new CustomException("RECORD_NOT_FOUND",
                        "No AutoJumpConfig found for id: " + config.getId() + " and tenantId: " + config.getTenantId());
            }

            AutoJumpConfig existing = existingList.get(0);
            validateDuplicate(config, config.getId());

            if (config.getIsActive() == null) {
                config.setIsActive(existing.getIsActive());
            }

            AuditDetails auditDetails = AuditDetails.builder()
                    .createdBy(existing.getAuditDetails().getCreatedBy())
                    .createdTime(existing.getAuditDetails().getCreatedTime())
                    .lastModifiedBy(uuid)
                    .lastModifiedTime(now)
                    .build();
            config.setAuditDetails(auditDetails);
        }

        repository.update(request);
        return request.getAutoJumpConfigs();
    }

    public List<AutoJumpConfig> search(AutoJumpConfigSearchCriteria criteria) {
        return repository.search(criteria);
    }

    private void validateDuplicate(AutoJumpConfig config, String excludeId) {
        AutoJumpConfigSearchCriteria criteria = AutoJumpConfigSearchCriteria.builder()
                .roleCode(config.getRoleCode())
                .tenantId(config.getTenantId())
                .category(config.getCategory())
                .subcategory(config.getSubcategory())
                .module(config.getModule())
                .build();

        List<AutoJumpConfig> matches = repository.search(criteria);
        for (AutoJumpConfig match : matches) {
            if (excludeId == null || !excludeId.equals(match.getId())) {
                throw new CustomException("DUPLICATE_RECORD",
                        "Configuration already exists for the given roleCode, tenantId, category, subcategory, and module.");
            }
        }
    }
}
