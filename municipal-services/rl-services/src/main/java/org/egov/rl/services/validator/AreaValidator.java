package org.egov.rl.services.validator;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.egov.rl.services.models.AreaRequest;
import org.egov.rl.services.models.RLArea;
import org.egov.rl.services.repository.AreaRepository;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Component
public class AreaValidator {

	@Autowired
	private AreaRepository areaRepository;

	public void validateCreate(AreaRequest request) {
		validateCommon(request);
		Map<String, Set<String>> codesByTenant = groupAndCheckBatchDuplicates(request.getAreas());

		Map<String, String> errorMap = new HashMap<>();
		for (Map.Entry<String, Set<String>> entry : codesByTenant.entrySet()) {
			Set<String> existing = areaRepository.findExistingCodes(entry.getKey(), entry.getValue());
			if (!existing.isEmpty()) {
				errorMap.put("DUPLICATE_AREA_CODE",
						"Area code(s) already exist for tenant " + entry.getKey() + ": " + existing);
			}
		}
		if (!errorMap.isEmpty()) {
			throw new CustomException(errorMap);
		}
	}

	public void validateUpdate(AreaRequest request) {
		validateCommon(request);
		Map<String, Set<String>> codesByTenant = groupAndCheckBatchDuplicates(request.getAreas());

		Map<String, String> errorMap = new HashMap<>();
		for (Map.Entry<String, Set<String>> entry : codesByTenant.entrySet()) {
			Set<String> existing = areaRepository.findExistingCodes(entry.getKey(), entry.getValue());
			Set<String> missing = new HashSet<>(entry.getValue());
			missing.removeAll(existing);
			if (!missing.isEmpty()) {
				errorMap.put("AREA_NOT_FOUND",
						"Area code(s) not found for tenant " + entry.getKey() + ": " + missing);
			}
		}
		if (!errorMap.isEmpty()) {
			throw new CustomException(errorMap);
		}
	}

	private void validateCommon(AreaRequest request) {
		if (request == null || CollectionUtils.isEmpty(request.getAreas())) {
			throw new CustomException("INVALID_AREA_REQUEST", "Areas list cannot be empty.");
		}
		String rootTenant = request.getTenantId();
		for (int i = 0; i < request.getAreas().size(); i++) {
			RLArea area = request.getAreas().get(i);
			if (area == null) {
				throw new CustomException("INVALID_AREA", "Area entry at index " + i + " cannot be null.");
			}
			if (!StringUtils.hasText(area.getTenantId()) && StringUtils.hasText(rootTenant)) {
				area.setTenantId(rootTenant.trim());
			}
			if (!StringUtils.hasText(area.getTenantId())) {
				throw new CustomException("INVALID_TENANT_ID", "tenantId is required for area at index " + i);
			}
			if (!StringUtils.hasText(area.getCode())) {
				throw new CustomException("INVALID_AREA_CODE", "code is required for area at index " + i);
			}
			if (!StringUtils.hasText(area.getName())) {
				throw new CustomException("INVALID_AREA_NAME", "name is required for area code " + area.getCode());
			}
			area.setTenantId(area.getTenantId().trim());
			area.setCode(area.getCode().trim());
			area.setName(area.getName().trim());
		}
	}

	private Map<String, Set<String>> groupAndCheckBatchDuplicates(List<RLArea> areas) {
		Map<String, Set<String>> codesByTenant = new LinkedHashMap<>();
		for (RLArea area : areas) {
			Set<String> codes = codesByTenant.computeIfAbsent(area.getTenantId(), k -> new HashSet<>());
			if (!codes.add(area.getCode())) {
				throw new CustomException("DUPLICATE_AREA_IN_REQUEST",
						"Duplicate area code '" + area.getCode() + "' for tenant '" + area.getTenantId() + "' in request.");
			}
		}
		return codesByTenant;
	}
}
