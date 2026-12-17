package org.egov.rl.services.service;

import java.time.Year;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.services.config.RentLeaseConfiguration;
import org.egov.rl.services.models.AuditDetails;
import org.egov.rl.services.models.GeoLocation;
import org.egov.rl.services.models.PropertyRequest;
import org.egov.rl.services.models.PropertySearchCriteria;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.RentPeriod;
import org.egov.rl.services.producer.AllotmentProducer;
import org.egov.rl.services.repository.PropertyRepository;
import org.egov.rl.services.util.RentLeaseUtil;
import org.egov.rl.services.validator.PropertyValidator;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Service
public class PropertyService {

	private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
	private static final Pattern EXISTING_PROP_ULB_PATTERN =
			Pattern.compile("^[A-Za-z]+-RL-([A-Za-z]{2,5})\\d{4}.*$");

	@Autowired
	private PropertyValidator propertyValidator;

	@Autowired
	private PropertyRepository propertyRepository;

	@Autowired
	private AllotmentProducer allotmentProducer;

	@Autowired
	private RentLeaseUtil util;

	@Autowired
	private RentLeaseConfiguration configs;

	public List<RLProperty> createProperties(PropertyRequest request) {
		propertyValidator.validateCreate(request);

		int missingPropertyIdCount = 0;
		for (RLProperty prop : request.getProperties()) {
			if (!StringUtils.hasText(prop.getPropertyId())) {
				missingPropertyIdCount++;
			}
		}

		List<Long> seqValues = propertyRepository.getNextPropertyIdSequenceValues(missingPropertyIdCount);
		if (missingPropertyIdCount > 0 && (seqValues == null || seqValues.size() < missingPropertyIdCount)) {
			throw new CustomException("PROPERTY_ID_GEN_ERROR", "Unable to generate propertyId sequence values.");
		}

		Map<String, String> configuredTenantCodes = parseTenantCodeMappings();
		Map<String, String> resolvedUlbCodes = new HashMap<>();

		int seqIndex = 0;
		int currentYear = Year.now(IST_ZONE).getValue();
		int seqDigits = (configs != null && configs.getPropertyIdSeqDigits() != null
				&& configs.getPropertyIdSeqDigits() > 0) ? configs.getPropertyIdSeqDigits() : 7;
		String actor = resolveActor(request.getRequestInfo());
		for (RLProperty prop : request.getProperties()) {
			if (!StringUtils.hasText(prop.getPropertyId())) {
				String ulbCode = resolvedUlbCodes.computeIfAbsent(prop.getTenantId(),
						t -> resolveUlbCode(t, prop.getAreaCode(), configuredTenantCodes));
				prop.setPropertyId(formatSequencePropertyId(
						prop.getTenantId(), ulbCode, currentYear, seqValues.get(seqIndex++), seqDigits));
			}
			if (prop.getId() == null || prop.getId().trim().isEmpty()) {
				prop.setId(UUID.randomUUID().toString());
			}
			if (prop.getIsActive() == null) {
				prop.setIsActive(Boolean.TRUE);
			}
			if (prop.getGeoLocation() == null) {
				prop.setGeoLocation(new GeoLocation());
			}
			AuditDetails audit = util.getAuditDetails(actor, true);
			prop.setAuditDetails(audit);
			enrichRentPeriods(prop, audit, true);
		}
		allotmentProducer.push(configs.getSaveRLPropertyTopic(), request);
		return request.getProperties();
	}

	public List<RLProperty> updateProperties(PropertyRequest request) {
		propertyValidator.validateUpdate(request);
		String actor = resolveActor(request.getRequestInfo());

		// When rents is omitted on update, preserve existing rent slabs so persister's delete+insert stays non-destructive
		Map<String, RLProperty> existingForRents = loadPropertiesNeedingRentPreservation(request.getProperties());

		for (RLProperty prop : request.getProperties()) {
			if (prop.getIsActive() == null) {
				prop.setIsActive(Boolean.TRUE);
			}
			if (prop.getGeoLocation() == null) {
				prop.setGeoLocation(new GeoLocation());
			}
			if (prop.getRents() == null) {
				RLProperty existing = existingForRents.get(prop.getTenantId() + "|" + prop.getPropertyId());
				if (existing != null && existing.getRents() != null) {
					prop.setRents(existing.getRents());
				}
			}
			AuditDetails audit = util.getAuditDetails(actor, false);
			prop.setAuditDetails(audit);
			enrichRentPeriods(prop, audit, false);
		}
		allotmentProducer.push(configs.getUpdateRLPropertyTopic(), request);
		return request.getProperties();
	}

	public List<RLProperty> searchProperties(PropertySearchCriteria criteria) {
		return propertyRepository.search(criteria);
	}

	private Map<String, RLProperty> loadPropertiesNeedingRentPreservation(List<RLProperty> properties) {
		Map<String, Set<String>> propIdsByTenant = new LinkedHashMap<>();
		for (RLProperty prop : properties) {
			if (prop.getRents() == null) {
				propIdsByTenant.computeIfAbsent(prop.getTenantId(), k -> new LinkedHashSet<>()).add(prop.getPropertyId());
			}
		}
		Map<String, RLProperty> existingMap = new HashMap<>();
		for (Map.Entry<String, Set<String>> entry : propIdsByTenant.entrySet()) {
			List<RLProperty> found = propertyRepository.search(PropertySearchCriteria.builder()
					.tenantId(entry.getKey())
					.propertyIds(entry.getValue())
					.limit((long) entry.getValue().size())
					.offset(0L)
					.build());
			if (!CollectionUtils.isEmpty(found)) {
				for (RLProperty p : found) {
					existingMap.put(p.getTenantId() + "|" + p.getPropertyId(), p);
				}
			}
		}
		return existingMap;
	}

	private void enrichRentPeriods(RLProperty prop, AuditDetails parentAudit, boolean isCreate) {
		if (CollectionUtils.isEmpty(prop.getRents())) {
			return;
		}
		for (RentPeriod rp : prop.getRents()) {
			if (rp == null) {
				continue;
			}
			if (!StringUtils.hasText(rp.getId())) {
				rp.setId(UUID.randomUUID().toString());
			}
			rp.setPropertyPkId(prop.getId());
			rp.setTenantId(prop.getTenantId());
			if (rp.getActive() == null) {
				rp.setActive(Boolean.TRUE);
			}
			if (isCreate || rp.getAuditDetails() == null) {
				rp.setAuditDetails(AuditDetails.builder()
						.createdBy(parentAudit.getCreatedBy() != null ? parentAudit.getCreatedBy() : parentAudit.getLastModifiedBy())
						.createdTime(parentAudit.getCreatedTime() != null ? parentAudit.getCreatedTime() : parentAudit.getLastModifiedTime())
						.lastModifiedBy(parentAudit.getLastModifiedBy())
						.lastModifiedTime(parentAudit.getLastModifiedTime())
						.build());
			} else {
				rp.getAuditDetails().setLastModifiedBy(parentAudit.getLastModifiedBy());
				rp.getAuditDetails().setLastModifiedTime(parentAudit.getLastModifiedTime());
			}
		}
	}

	private String formatSequencePropertyId(String tenantId, String ulbCode, int year, Long seqValue, int seqDigits) {
		String statePrefix = "PB";
		if (StringUtils.hasText(tenantId)) {
			String[] parts = tenantId.trim().split("\\.");
			if (parts.length > 0 && StringUtils.hasText(parts[0])) {
				statePrefix = parts[0].trim().toUpperCase();
			}
		}
		String seqStr = String.format("%0" + seqDigits + "d", seqValue);
		return statePrefix + "-RL-" + ulbCode + year + seqStr;
	}

	private String resolveUlbCode(String tenantId, String areaCode, Map<String, String> configuredMap) {
		if (StringUtils.hasText(tenantId)) {
			String configured = configuredMap.get(tenantId.trim().toLowerCase());
			if (StringUtils.hasText(configured)) {
				return configured;
			}
			String existingPropId = propertyRepository.findSamplePropertyIdForTenant(tenantId);
			if (StringUtils.hasText(existingPropId)) {
				Matcher m = EXISTING_PROP_ULB_PATTERN.matcher(existingPropId.trim());
				if (m.matches()) {
					return m.group(1).toUpperCase();
				}
			}
		}
		if (StringUtils.hasText(areaCode) && areaCode.contains("_")) {
			String prefix = areaCode.substring(0, areaCode.indexOf('_')).trim().toUpperCase();
			if (prefix.matches("^[A-Z]{2,5}$")) {
				return prefix;
			}
		}
		if (StringUtils.hasText(tenantId)) {
			String[] parts = tenantId.trim().split("\\.");
			String city = (parts.length > 1 && StringUtils.hasText(parts[1])) ? parts[1].trim() : parts[0].trim();
			String alphaOnly = city.replaceAll("[^A-Za-z]", "").toUpperCase();
			if (alphaOnly.length() >= 2) {
				return alphaOnly.substring(0, 2);
			}
			if (!alphaOnly.isEmpty()) {
				return alphaOnly;
			}
		}
		return "ULB";
	}

	private Map<String, String> parseTenantCodeMappings() {
		Map<String, String> map = new HashMap<>();
		String raw = configs != null ? configs.getPropertyIdTenantCodes() : null;
		if (!StringUtils.hasText(raw)) {
			return map;
		}
		for (String entry : raw.split(",")) {
			String[] kv = entry.split(":");
			if (kv.length == 2 && StringUtils.hasText(kv[0]) && StringUtils.hasText(kv[1])) {
				map.put(kv[0].trim().toLowerCase(), kv[1].trim().toUpperCase());
			}
		}
		return map;
	}

	private String resolveActor(RequestInfo requestInfo) {
		if (requestInfo != null && requestInfo.getUserInfo() != null && requestInfo.getUserInfo().getUuid() != null) {
			return requestInfo.getUserInfo().getUuid();
		}
		return "SYSTEM";
	}
}
