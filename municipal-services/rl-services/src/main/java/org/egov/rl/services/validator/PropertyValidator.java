package org.egov.rl.services.validator;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.egov.rl.services.models.PropertyRequest;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.RentPeriod;
import org.egov.rl.services.repository.AreaRepository;
import org.egov.rl.services.repository.PropertyRepository;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Component
public class PropertyValidator {

	@Autowired
	private PropertyRepository propertyRepository;

	@Autowired
	private AreaRepository areaRepository;

	public void validateCreate(PropertyRequest request) {
		validateCommon(request, false);
		Map<String, Set<String>> propIdsByTenant = groupAndCheckBatchDuplicates(request.getProperties());
		Map<String, Set<String>> areaCodesByTenant = collectAreaCodesByTenant(request.getProperties());

		Map<String, String> errorMap = new HashMap<>();
		for (Map.Entry<String, Set<String>> entry : propIdsByTenant.entrySet()) {
			Set<String> existing = propertyRepository.findExistingPropertyIds(entry.getKey(), entry.getValue());
			if (!existing.isEmpty()) {
				errorMap.put("DUPLICATE_PROPERTY_ID",
						"Property ID(s) already exist for tenant " + entry.getKey() + ": " + existing);
			}
		}

		for (Map.Entry<String, Set<String>> entry : areaCodesByTenant.entrySet()) {
			Set<String> activeAreas = areaRepository.findActiveCodes(entry.getKey(), entry.getValue());
			Set<String> missing = new HashSet<>(entry.getValue());
			missing.removeAll(activeAreas);
			if (!missing.isEmpty()) {
				errorMap.put("INVALID_AREA_CODE",
						"Active area code(s) not found for tenant " + entry.getKey() + ": " + missing);
			}
		}

		if (!errorMap.isEmpty()) {
			throw new CustomException(errorMap);
		}
	}

	public void validateUpdate(PropertyRequest request) {
		validateCommon(request, true);
		Map<String, Set<String>> propIdsByTenant = groupAndCheckBatchDuplicates(request.getProperties());
		Map<String, Set<String>> areaCodesByTenant = collectAreaCodesByTenant(request.getProperties());

		Map<String, String> errorMap = new HashMap<>();
		Map<String, Map<String, String>> pkIdsByTenant = new HashMap<>();

		for (Map.Entry<String, Set<String>> entry : propIdsByTenant.entrySet()) {
			Map<String, String> existingMap = propertyRepository.findPropertyPkIdsByPropertyId(entry.getKey(), entry.getValue());
			pkIdsByTenant.put(entry.getKey(), existingMap);
			Set<String> missing = new HashSet<>(entry.getValue());
			missing.removeAll(existingMap.keySet());
			if (!missing.isEmpty()) {
				errorMap.put("PROPERTY_NOT_FOUND",
						"Property ID(s) not found for tenant " + entry.getKey() + ": " + missing);
			}
		}

		for (Map.Entry<String, Set<String>> entry : areaCodesByTenant.entrySet()) {
			Set<String> existingAreas = areaRepository.findExistingCodes(entry.getKey(), entry.getValue());
			Set<String> missing = new HashSet<>(entry.getValue());
			missing.removeAll(existingAreas);
			if (!missing.isEmpty()) {
				errorMap.put("INVALID_AREA_CODE",
						"Area code(s) not found for tenant " + entry.getKey() + ": " + missing);
			}
		}

		if (!errorMap.isEmpty()) {
			throw new CustomException(errorMap);
		}

		for (RLProperty prop : request.getProperties()) {
			Map<String, String> tenantMap = pkIdsByTenant.get(prop.getTenantId());
			if (tenantMap != null) {
				prop.setId(tenantMap.get(prop.getPropertyId()));
			}
		}
	}

	private void validateCommon(PropertyRequest request, boolean requirePropertyId) {
		if (request == null || CollectionUtils.isEmpty(request.getProperties())) {
			throw new CustomException("INVALID_PROPERTY_REQUEST", "RLProperties list cannot be empty.");
		}
		String rootTenant = request.getTenantId();
		for (int i = 0; i < request.getProperties().size(); i++) {
			RLProperty prop = request.getProperties().get(i);
			if (prop == null) {
				throw new CustomException("INVALID_PROPERTY", "Property entry at index " + i + " cannot be null.");
			}
			if (!StringUtils.hasText(prop.getTenantId()) && StringUtils.hasText(rootTenant)) {
				prop.setTenantId(rootTenant.trim());
			}
			if (!StringUtils.hasText(prop.getTenantId())) {
				throw new CustomException("INVALID_TENANT_ID", "tenantId is required for property at index " + i);
			}
			if (requirePropertyId && !StringUtils.hasText(prop.getPropertyId())) {
				throw new CustomException("INVALID_PROPERTY_ID", "propertyId is required for property at index " + i);
			}
			if (!StringUtils.hasText(prop.getPropertyName())) {
				throw new CustomException("INVALID_PROPERTY_NAME",
						"propertyName is required for property at index " + i);
			}

			prop.setTenantId(prop.getTenantId().trim());
			prop.setPropertyId(StringUtils.hasText(prop.getPropertyId()) ? prop.getPropertyId().trim() : null);
			prop.setPropertyName(prop.getPropertyName().trim());
			if (StringUtils.hasText(prop.getAreaCode())) {
				prop.setAreaCode(prop.getAreaCode().trim());
			} else {
				prop.setAreaCode(null);
			}

			String propLabel = prop.getPropertyId() != null ? prop.getPropertyId() : ("index " + i);
			validateNonNegativeDecimalString(prop.getBaseRent(), "baseRent", propLabel);
			validateNonNegativeDecimalString(prop.getSecurityDeposit(), "securityDeposit", propLabel);

			if (prop.getPropertySizeOrArea() != null && prop.getPropertySizeOrArea() < 0) {
				throw new CustomException("INVALID_PROPERTY_AREA",
						"propertySizeOrArea cannot be negative for property " + propLabel);
			}
			if (prop.getPenaltyRate() != null && prop.getPenaltyRate().compareTo(BigDecimal.ZERO) < 0) {
				throw new CustomException("INVALID_PENALTY_RATE",
						"penaltyRate cannot be negative for property " + propLabel);
			}
			if (prop.getPenaltyFlatAmount() != null && prop.getPenaltyFlatAmount().compareTo(BigDecimal.ZERO) < 0) {
				throw new CustomException("INVALID_PENALTY_FLAT_AMOUNT",
						"penaltyFlatAmount cannot be negative for property " + propLabel);
			}

			if (!CollectionUtils.isEmpty(prop.getRents())) {
				for (RentPeriod rp : prop.getRents()) {
					if (rp == null || !StringUtils.hasText(rp.getFromPeriod()) || rp.getRent() == null) {
						throw new CustomException("INVALID_RENT_PERIOD",
								"Each rent period requires fromPeriod and rent for property " + propLabel);
					}
					if (rp.getRent().compareTo(BigDecimal.ZERO) < 0) {
						throw new CustomException("INVALID_RENT_PERIOD",
								"Rent period amount cannot be negative for property " + propLabel);
					}
				}
			}
		}
	}

	private void validateNonNegativeDecimalString(String value, String fieldName, String propertyId) {
		if (!StringUtils.hasText(value)) {
			return;
		}
		try {
			BigDecimal parsed = new BigDecimal(value.trim());
			if (parsed.compareTo(BigDecimal.ZERO) < 0) {
				throw new CustomException("INVALID_" + fieldName.toUpperCase(),
						fieldName + " cannot be negative for propertyId " + propertyId);
			}
		} catch (NumberFormatException ex) {
			throw new CustomException("INVALID_" + fieldName.toUpperCase(),
					fieldName + " must be a valid number for propertyId " + propertyId);
		}
	}

	private Map<String, Set<String>> groupAndCheckBatchDuplicates(List<RLProperty> properties) {
		Map<String, Set<String>> idsByTenant = new LinkedHashMap<>();
		for (RLProperty prop : properties) {
			if (!StringUtils.hasText(prop.getPropertyId())) {
				continue;
			}
			Set<String> ids = idsByTenant.computeIfAbsent(prop.getTenantId(), k -> new HashSet<>());
			if (!ids.add(prop.getPropertyId())) {
				throw new CustomException("DUPLICATE_PROPERTY_IN_REQUEST",
						"Duplicate propertyId '" + prop.getPropertyId() + "' for tenant '" + prop.getTenantId() + "' in request.");
			}
		}
		return idsByTenant;
	}

	private Map<String, Set<String>> collectAreaCodesByTenant(List<RLProperty> properties) {
		Map<String, Set<String>> codesByTenant = new LinkedHashMap<>();
		for (RLProperty prop : properties) {
			if (StringUtils.hasText(prop.getAreaCode())) {
				codesByTenant.computeIfAbsent(prop.getTenantId(), k -> new HashSet<>()).add(prop.getAreaCode().trim());
			}
		}
		return codesByTenant;
	}
}
