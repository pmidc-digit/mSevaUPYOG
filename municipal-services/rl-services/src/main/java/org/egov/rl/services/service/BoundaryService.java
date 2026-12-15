package org.egov.rl.services.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.egov.rl.services.config.RentLeaseConfiguration;
import org.egov.rl.services.models.AllotmentRequest;
import org.egov.rl.services.models.PropertyReportSearchRequest;
import org.egov.rl.services.models.PropertySearchCriteria;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.SearchProperty;
import org.egov.rl.services.repository.PropertyRepository;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class BoundaryService {

	private static final Pattern JSONPATH_EQ_PATTERN =
			Pattern.compile("@\\.([A-Za-z0-9_]+)\\s*==\\s*['\"]([^'\"]*)['\"]");

	@Value("${egov.location.host}")
	private String locationHost;

	@Value("${egov.location.context.path}")
	private String locationContextPath;

	@Value("${egov.location.endpoint}")
	private String locationEndpoint;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private RentLeaseConfiguration configs;

	@Autowired
	RestTemplate restTemplate;

	@Autowired
	private PropertyRepository propertyRepository;

	public List<RLProperty> loadPropertyData(PropertyReportSearchRequest propertyReportSearchRequest) {
		try {
			SearchProperty searchProperty = propertyReportSearchRequest != null
					? propertyReportSearchRequest.getSearchProperty()
					: null;
			if (searchProperty == null || !StringUtils.hasText(searchProperty.getTenantId())) {
				throw new CustomException("PROPERTY ID TENANT ID INFO ERROR",
						"tenantId cannot be empty, please provide valid tenantId information");
			}

			long maxLimit = configs != null && configs.getMaxSearchLimit() != null
					? configs.getMaxSearchLimit()
					: 5000L;

			PropertySearchCriteria.PropertySearchCriteriaBuilder criteriaBuilder = PropertySearchCriteria.builder()
					.tenantId(searchProperty.getTenantId().trim())
					.isActive(Boolean.TRUE)
					.limit(maxLimit)
					.offset(0L);

			applyFilterExpression(searchProperty.getFilter(), criteriaBuilder);

			return propertyRepository.search(criteriaBuilder.build());
		} catch (CustomException e) {
			throw e;
		} catch (Exception e) {
			log.error("Error loading property data from DB", e);
			throw new CustomException("PROPERTY LOADING ERROR",
					"property loading error from DB, please provide valid tenantId information");
		}
	}

	public List<RLProperty> allPropertyList(AllotmentRequest allotementRequest) {
		String propertyId = Optional.ofNullable(allotementRequest.getAllotment().get(0).getPropertyId()).orElse(null);
		String tenantId = Optional.ofNullable(allotementRequest.getAllotment().get(0).getTenantId()).orElse(null);
		try {
			if (!StringUtils.hasText(tenantId)) {
				throw new CustomException("PROPERTY ID TENANT ID INFO ERROR",
						"propertyId cannot be wrong, please provide the valid propertyId and tenentId information");
			}
			long maxLimit = configs != null && configs.getMaxSearchLimit() != null
					? configs.getMaxSearchLimit()
					: 5000L;
			PropertySearchCriteria criteria = PropertySearchCriteria.builder()
					.tenantId(tenantId.trim())
					.propertyId(StringUtils.hasText(propertyId) ? propertyId.trim() : null)
					.limit(maxLimit)
					.offset(0L)
					.build();
			return propertyRepository.search(criteria);
		} catch (CustomException e) {
			throw e;
		} catch (Exception e) {
			log.error("Error loading property list from DB for tenant {} property {}", tenantId, propertyId, e);
			throw new CustomException("PROPERTY LOADING ERROR",
					"property loading error from DB, please provide valid tenantId information");
		}
	}

	public void validateAndLoadPropertyData(AllotmentRequest allotementRequest, Map<String, String> errorMap) {
		try {
			String propertyId = Optional.ofNullable(allotementRequest.getAllotment().get(0).getPropertyId()).orElse(null);
			String tenantId = Optional.ofNullable(allotementRequest.getAllotment().get(0).getTenantId()).orElse(null);

			if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(propertyId)) {
				throw new CustomException("PROPERTY ID TENANT ID INFO ERROR",
						"propertyId and tenantId cannot be wrong, please provide the valid propertyId and tenentId information");
			}

			PropertySearchCriteria criteria = PropertySearchCriteria.builder()
					.tenantId(tenantId.trim())
					.propertyId(propertyId.trim())
					.limit(1L)
					.offset(0L)
					.build();
			List<RLProperty> rlProps = propertyRepository.search(criteria);

			if (CollectionUtils.isEmpty(rlProps)) {
				throw new CustomException("PROPERTY ID TENANT ID INFO ERROR",
						"propertyId and tenantId cannot be wrong, please provide the valid propertyId and tenentId information");
			}

			JsonNode dbPropertyNode = mapper.valueToTree(rlProps);
			JsonNode existingAdditionalDetails = allotementRequest.getAllotment().get(0).getAdditionalDetails();

			ObjectNode mergedDetails = mapper.createObjectNode();
			// Preserve existing "propertyDetails" array shape expected by rl-calculator and enrichment
			mergedDetails.set("propertyDetails", dbPropertyNode);

			if (existingAdditionalDetails != null && !existingAdditionalDetails.isNull()) {
				existingAdditionalDetails.fields().forEachRemaining(entry -> {
					mergedDetails.set(entry.getKey(), entry.getValue());
				});
			}

			allotementRequest.getAllotment().get(0).setAdditionalDetails(mergedDetails);

			if (errorMap != null && !errorMap.isEmpty()) {
				throw new CustomException(errorMap);
			}
		} catch (CustomException e) {
			throw e;
		} catch (Exception e) {
			log.error("Error validating/loading property from DB", e);
			throw new CustomException("TENANT ID INFO ERROR",
					"TENANT ID is wrong, please provide the valid tenentId information");
		}
	}

	private void applyFilterExpression(String filter, PropertySearchCriteria.PropertySearchCriteriaBuilder builder) {
		if (!StringUtils.hasText(filter)) {
			return;
		}
		Matcher matcher = JSONPATH_EQ_PATTERN.matcher(filter);
		while (matcher.find()) {
			String field = matcher.group(1);
			String value = matcher.group(2);
			if (!StringUtils.hasText(value)) {
				continue;
			}
			switch (field) {
			case "propertyId":
				builder.propertyId(value.trim());
				break;
			case "areaCode":
				builder.areaCode(value.trim());
				break;
			case "allotmentType":
				builder.allotmentType(value.trim());
				break;
			case "propertyName":
				builder.propertyName(value.trim());
				break;
			default:
				log.debug("Ignoring unsupported property filter attribute '{}'", field);
				break;
			}
		}
	}

}
