package org.egov.rl.calculator.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.stream.Collectors;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.rl.calculator.producer.Producer;
import org.egov.rl.calculator.repository.DemandRepository;
import org.egov.rl.calculator.repository.ServiceRequestRepository;
import org.egov.rl.calculator.util.Configurations;
import org.egov.rl.calculator.util.PropertyUtil;
import org.egov.rl.calculator.util.RLConstants;
import org.egov.rl.calculator.web.models.AllotmentDetails;
import org.egov.rl.calculator.web.models.AllotmentRequest;
import org.egov.rl.calculator.web.models.AllotmentSearchResponse;
import org.egov.rl.calculator.web.models.RLProperty;
import org.egov.rl.calculator.web.models.RentRevision;
import org.egov.rl.calculator.web.models.UserDetailResponse;
import org.egov.rl.calculator.web.models.demand.Status;
import org.egov.rl.calculator.web.models.property.AuditDetails;
import org.egov.rl.calculator.web.models.property.RequestInfoWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Service to perform the Auto Escalation process
 * 
 *  @author Roshan chaudhary
 */
@Service
@Slf4j
public class RLAutoEscalationService {
	
	private final ObjectMapper mapper;
	private final UserService userService;
	private final Configurations config;
	private final ServiceRequestRepository serviceRequestRepository;
	private final DemandRepository demandRepository;
	private final Producer producer;
	private final PropertyUtil propertyUtil;
		
	@Autowired
	public RLAutoEscalationService(ObjectMapper mapper,
			UserService userService,
			Configurations config,
			ServiceRequestRepository serviceRequestRepository,
			DemandRepository demandRepository,
			Producer producer,
			PropertyUtil propertyUtil) {
		this.mapper = mapper;
		this.userService = userService;
		this.config = config;
		this.serviceRequestRepository = serviceRequestRepository;
		this.demandRepository = demandRepository;
		this.producer = producer;
		this.propertyUtil = propertyUtil;
	}

	/**
	 * Create the RequestInfo object of the System user
	 * 
	 * @return RequestInfo object
	 */
	public RequestInfo getDefaultRequestInfo() {
		RequestInfo requestInfo = new RequestInfo();

		UserDetailResponse ownerInfo = userService.searchSystemUser();
		User user = mapper.convertValue(ownerInfo.getUser().get(0), User.class);

		List<Role> r = user.getRoles().stream().map(d -> {
			d = Role.builder().code(d.getCode()).id(d.getId()).name(d.getName()).tenantId(d.getTenantId()).build();
			return d;
		}).collect(Collectors.toList());
		user.setRoles(r);
		
		requestInfo.setApiId("Rainmaker");
		requestInfo.setAuthToken("128b3831-98ab-4ac3-9424-545aecbe05c3");
		requestInfo.setMsgId("1756728031554|en_IN");
		requestInfo.setPlainAccessRequest(null);
		requestInfo.setUserInfo(user);
		
		return requestInfo;
	}

	public void processAutoEscalation() {
		log.info("Processing Auto Escalation");
		RequestInfo requestInfo = getDefaultRequestInfo();
		List<String> tenantIds = demandRepository.getDistinctTenantIds();
		for (String tenantId : tenantIds) {
			try {
				List<AllotmentDetails> activeAllotments = fetchActiveAllotmentApplications(tenantId, requestInfo);
				if (CollectionUtils.isEmpty(activeAllotments)) {
					continue;
				}
				for (AllotmentDetails allotment : activeAllotments) {
					try {
						processAllotmentEscalation(allotment, requestInfo);
					} catch (Exception e) {
						log.error("Error processing escalation for allotment application " + allotment.getApplicationNumber(), e);
					}
				}
			} catch (Exception e) {
				log.error("Error processing escalation for tenant: " + tenantId, e);
			}
		}
	}

	private List<AllotmentDetails> fetchActiveAllotmentApplications(String tenantId, RequestInfo requestInfo) {
		RequestInfoWrapper requestInfoWrapper = RequestInfoWrapper.builder().requestInfo(requestInfo).build();

		String baseHost = config.getRlServiceHost();
		String basePath = config.getRlSearchEndpoint();

		Set<Status> statusSet = new HashSet<>(Arrays.asList(
				Status.APPROVED,
				Status.FORWARD_FOT_SETLEMENT,
				Status.PENDING_FOR_PAYMENT,
				Status.REQUEST_FOR_DISCONNECTION
		));
		StringJoiner joiner = new StringJoiner(",");
		statusSet.stream().filter(Objects::nonNull).map(Status::name).forEach(joiner::add);
		String statuses = joiner.toString();

		List<AllotmentDetails> allAllotments = new ArrayList<>();
		int offset = 0;
		while (true) {
			UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseHost).path(basePath)
					.queryParam("tenantId", tenantId)
					.queryParam("status", statuses)
					.queryParam("isExpaireFlag", false)
					.queryParam("limit", SEARCH_PAGE_SIZE)
					.queryParam("offset", offset);

			String url = builder.build().toUriString();
			log.info("AUTO ESCALATION ALLOTMENT SEARCH URI: " + url);
			try {
				Object result = serviceRequestRepository.fetchResult(new StringBuilder(url), requestInfoWrapper).get();
				AllotmentSearchResponse response = mapper.convertValue(result, AllotmentSearchResponse.class);
				List<AllotmentDetails> page = (response != null) ? response.getAllotment() : null;
				if (CollectionUtils.isEmpty(page)) {
					break;
				}
				allAllotments.addAll(page);
				if (page.size() < SEARCH_PAGE_SIZE) {
					break;
				}
				offset += SEARCH_PAGE_SIZE;
			} catch (Exception e) {
				log.error("Error while fetching active allotment applications for tenant {} at offset {}: {}",
						tenantId, offset, e.getMessage(), e);
				break;
			}
		}
		return allAllotments;
	}

	private static final int SEARCH_PAGE_SIZE = 200;
	private static final int DEFAULT_INCREMENT_PERIOD_MONTHS = 12;

	// Prefer the active revision so an older deactivated row with a newer revisionDate cannot block escalation or billing.
	static final Comparator<RentRevision> REVISION_ORDER = Comparator
			.comparing((RentRevision r) -> Boolean.TRUE.equals(r.getActive()))
			.thenComparing(RentRevision::getRevisionDate, Comparator.nullsFirst(Long::compareTo))
			.thenComparing(r -> (r.getAuditDetails() != null && r.getAuditDetails().getCreatedTime() != null)
					? r.getAuditDetails().getCreatedTime() : 0L);

	public void processAllotmentEscalation(AllotmentDetails allotment, RequestInfo requestInfo) {
		processAllotmentEscalation(allotment, requestInfo, System.currentTimeMillis());
	}

	void processAllotmentEscalation(AllotmentDetails allotment, RequestInfo requestInfo, long currentTime) {
		if (allotment == null) {
			return;
		}
		String tenantId = allotment.getTenantId();
		JsonNode additionalDetails = allotment.getAdditionalDetails();

		List<RentRevision> revisions = allotment.getRentRevisions();
		RentRevision latestRevision = null;
		if (!CollectionUtils.isEmpty(revisions)) {
			latestRevision = revisions.stream()
					.filter(r -> r.getRevisionDate() != null)
					.max(REVISION_ORDER)
					.orElse(null);
		}

		BigDecimal incrementPercentage = null;
		Long nextRevisionDate = null;

		if (latestRevision != null) {
			incrementPercentage = latestRevision.getIncrementPercentage();
			nextRevisionDate = latestRevision.getNextRevisionDate();
		}
		if (incrementPercentage == null) {
			incrementPercentage = readIncrementPercentage(additionalDetails);
		}
		if (nextRevisionDate == null) {
			nextRevisionDate = readNextRevisionDate(additionalDetails);
		}

		if (incrementPercentage == null || incrementPercentage.compareTo(BigDecimal.ZERO) <= 0 || nextRevisionDate == null) {
			return;
		}

		if (currentTime < nextRevisionDate) {
			return;
		}

		BigDecimal currentRent = (latestRevision != null && latestRevision.getRevisedRent() != null)
				? latestRevision.getRevisedRent()
				: resolveBaseRent(allotment, requestInfo, tenantId, additionalDetails);
		if (currentRent == null || currentRent.compareTo(BigDecimal.ZERO) <= 0) {
			log.warn("Base/current rent missing or non-positive for allotment {}, skipping escalation.",
					allotment.getApplicationNumber());
			return;
		}

		int incrementPeriodMonths = readIncrementPeriodMonths(additionalDetails);

		// Snapshot prior revision state so a failed Kafka push never leaves unpersisted revisions in memory.
		boolean hadRevisionsList = revisions != null;
		int originalSize = hadRevisionsList ? revisions.size() : 0;
		List<Boolean> originalActiveFlags = new ArrayList<>(originalSize);
		List<String> originalModifiedBy = new ArrayList<>(originalSize);
		List<Long> originalModifiedTimes = new ArrayList<>(originalSize);
		if (hadRevisionsList) {
			for (RentRevision rev : revisions) {
				originalActiveFlags.add(rev.getActive());
				originalModifiedBy.add(rev.getAuditDetails() != null ? rev.getAuditDetails().getLastModifiedBy() : null);
				originalModifiedTimes.add(rev.getAuditDetails() != null ? rev.getAuditDetails().getLastModifiedTime() : null);
				rev.setActive(false);
				if (rev.getAuditDetails() != null) {
					rev.getAuditDetails().setLastModifiedBy("SYSTEM");
					rev.getAuditDetails().setLastModifiedTime(currentTime);
				}
			}
		}

		BigDecimal startingRent = currentRent;
		Long effectiveRevisionDate = nextRevisionDate;
		RentRevision lastAppliedRevision = null;

		while (effectiveRevisionDate != null && currentTime >= effectiveRevisionDate) {
			BigDecimal escalationAmount = currentRent.multiply(incrementPercentage)
					.divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
			BigDecimal revisedRent = currentRent.add(escalationAmount);

			long nextNextRevisionDate = Instant.ofEpochMilli(effectiveRevisionDate)
					.atZone(ZoneId.of(RLConstants.TIME_ZONE))
					.toLocalDate()
					.plusMonths(incrementPeriodMonths)
					.atStartOfDay(ZoneId.of(RLConstants.TIME_ZONE))
					.toInstant()
					.toEpochMilli();

			if (nextNextRevisionDate <= effectiveRevisionDate) {
				log.warn("Computed nextRevisionDate {} did not advance past {} for allotment {}, stopping escalation.",
						nextNextRevisionDate, effectiveRevisionDate, allotment.getApplicationNumber());
				break;
			}

			if (lastAppliedRevision != null) {
				lastAppliedRevision.setActive(false);
			}

			lastAppliedRevision = RentRevision.builder()
					.id(UUID.randomUUID().toString())
					.allotmentId(allotment.getId())
					.revisedRent(revisedRent)
					.revisionDate(effectiveRevisionDate)
					.nextRevisionDate(nextNextRevisionDate)
					.incrementPercentage(incrementPercentage)
					.tenantId(tenantId)
					.active(true)
					.auditDetails(AuditDetails.builder()
							.createdBy("SYSTEM")
							.createdTime(currentTime)
							.lastModifiedBy("SYSTEM")
							.lastModifiedTime(currentTime)
							.build())
					.build();

			allotment.addRentRevisionsItem(lastAppliedRevision);
			currentRent = revisedRent;
			effectiveRevisionDate = nextNextRevisionDate;
		}

		if (lastAppliedRevision == null) {
			restoreRevisionSnapshot(allotment, hadRevisionsList, originalSize,
					originalActiveFlags, originalModifiedBy, originalModifiedTimes);
			return;
		}

		AllotmentRequest updateRequest = AllotmentRequest.builder()
				.requestInfo(requestInfo)
				.allotment(Collections.singletonList(allotment))
				.build();

		log.info("Applying auto escalation for allotment {}: {} -> {} (nextRevisionDate={})",
				allotment.getApplicationNumber(), startingRent, currentRent, lastAppliedRevision.getNextRevisionDate());
		try {
			producer.push(config.getUpdateAllotmentTopic(), updateRequest);
		} catch (Exception e) {
			restoreRevisionSnapshot(allotment, hadRevisionsList, originalSize,
					originalActiveFlags, originalModifiedBy, originalModifiedTimes);
			throw e;
		}
	}

	private void restoreRevisionSnapshot(AllotmentDetails allotment, boolean hadRevisionsList, int originalSize,
			List<Boolean> originalActiveFlags, List<String> originalModifiedBy, List<Long> originalModifiedTimes) {
		if (!hadRevisionsList) {
			allotment.setRentRevisions(null);
			return;
		}
		List<RentRevision> revisions = allotment.getRentRevisions();
		if (revisions == null) {
			return;
		}
		while (revisions.size() > originalSize) {
			revisions.remove(revisions.size() - 1);
		}
		for (int i = 0; i < originalSize && i < revisions.size(); i++) {
			RentRevision rev = revisions.get(i);
			rev.setActive(originalActiveFlags.get(i));
			if (rev.getAuditDetails() != null) {
				rev.getAuditDetails().setLastModifiedBy(originalModifiedBy.get(i));
				rev.getAuditDetails().setLastModifiedTime(originalModifiedTimes.get(i));
			}
		}
	}

	private BigDecimal resolveBaseRent(AllotmentDetails allotment, RequestInfo requestInfo, String tenantId,
			JsonNode additionalDetails) {
		try {
			List<RLProperty> properties = propertyUtil.getCalculateAmount(allotment.getPropertyId(),
					requestInfo, tenantId, RLConstants.RL_MASTER_MODULE_NAME);
			if (!CollectionUtils.isEmpty(properties)) {
				BigDecimal mdmsBaseRent = parsePositiveOrZeroDecimal(properties.get(0).getBaseRent());
				if (mdmsBaseRent != null) {
					return mdmsBaseRent;
				}
			}
		} catch (Exception e) {
			log.warn("Error fetching property {} from MDMS for allotment {}: {}",
					allotment.getPropertyId(), allotment.getApplicationNumber(), e.getMessage());
		}

		JsonNode propDetails = additionalDetails != null ? additionalDetails.path("propertyDetails") : null;
		JsonNode propNode = (propDetails != null && propDetails.isArray() && propDetails.size() > 0)
				? propDetails.get(0) : null;
		if (propNode != null && propNode.hasNonNull("baseRent")) {
			BigDecimal fromProp = parsePositiveOrZeroDecimal(propNode.get("baseRent").asText());
			if (fromProp != null) {
				return fromProp;
			}
		}
		if (additionalDetails != null && additionalDetails.hasNonNull("baseRent")) {
			return parsePositiveOrZeroDecimal(additionalDetails.get("baseRent").asText());
		}
		return null;
	}

	private int readIncrementPeriodMonths(JsonNode additionalDetails) {
		JsonNode node = findAdditionalField(additionalDetails, "incrementPeriodMonths");
		if (node != null) {
			int months = node.isNumber() ? node.asInt() : parseIntOrDefault(node.asText(), 0);
			if (months > 0) {
				return months;
			}
		}
		return DEFAULT_INCREMENT_PERIOD_MONTHS;
	}

	private BigDecimal readIncrementPercentage(JsonNode additionalDetails) {
		JsonNode node = findAdditionalField(additionalDetails, "incrementPercentage");
		return node != null ? parsePositiveOrZeroDecimal(node.asText()) : null;
	}

	private Long readNextRevisionDate(JsonNode additionalDetails) {
		JsonNode node = findAdditionalField(additionalDetails, "nextRevisionDate");
		if (node == null) {
			return null;
		}
		long value = node.isNumber() ? node.asLong(0L) : parseLongOrDefault(node.asText(), 0L);
		return value > 0 ? value : null;
	}

	/**
	 * Resolves a field from root {@code additionalDetails} first, then falls back to {@code propertyDetails[0]},
	 * matching {@code AllotmentEnrichmentService.enrichRentRevision}.
	 */
	private JsonNode findAdditionalField(JsonNode additionalDetails, String fieldName) {
		if (additionalDetails == null || StringUtils.isBlank(fieldName)) {
			return null;
		}
		if (hasUsableValue(additionalDetails, fieldName)) {
			return additionalDetails.get(fieldName);
		}
		JsonNode propDetails = additionalDetails.path("propertyDetails");
		if (propDetails.isArray() && propDetails.size() > 0) {
			JsonNode propNode = propDetails.get(0);
			if (hasUsableValue(propNode, fieldName)) {
				return propNode.get(fieldName);
			}
		}
		return null;
	}

	private static boolean hasUsableValue(JsonNode node, String fieldName) {
		if (node == null || !node.hasNonNull(fieldName)) {
			return false;
		}
		String text = node.get(fieldName).asText();
		return StringUtils.isNotBlank(text) && !"null".equalsIgnoreCase(text.trim());
	}

	private BigDecimal parsePositiveOrZeroDecimal(String raw) {
		if (StringUtils.isBlank(raw) || "null".equalsIgnoreCase(raw.trim())) {
			return null;
		}
		try {
			return new BigDecimal(raw.trim());
		} catch (NumberFormatException e) {
			log.warn("Invalid decimal value '{}' in auto escalation", raw);
			return null;
		}
	}

	private int parseIntOrDefault(String raw, int defaultVal) {
		if (StringUtils.isBlank(raw)) {
			return defaultVal;
		}
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException e) {
			return defaultVal;
		}
	}

	private long parseLongOrDefault(String raw, long defaultVal) {
		if (StringUtils.isBlank(raw)) {
			return defaultVal;
		}
		try {
			return Long.parseLong(raw.trim());
		} catch (NumberFormatException e) {
			return defaultVal;
		}
	}
}
