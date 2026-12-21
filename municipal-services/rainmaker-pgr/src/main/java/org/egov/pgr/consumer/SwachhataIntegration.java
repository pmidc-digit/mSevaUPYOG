package org.egov.pgr.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.mdms.model.MasterDetail;
import org.egov.mdms.model.MdmsCriteria;
import org.egov.mdms.model.MdmsCriteriaReq;
import org.egov.mdms.model.ModuleDetail;
import org.egov.pgr.contract.Address;
import org.egov.pgr.contract.ServiceRequest;
import org.egov.pgr.model.ActionInfo;
import org.egov.pgr.model.Service;
import org.egov.pgr.model.user.UserResponse;
import org.egov.pgr.producer.PGRProducer;
import org.egov.pgr.repository.ServiceRequestRepository;
import org.egov.pgr.repository.SwachhataRetryRepository;
import org.egov.pgr.service.GrievanceService;
import org.egov.pgr.utils.PGRConstants;
import org.egov.pgr.utils.WorkFlowConfigs;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * SwachhataIntegration - integrates PGR complaints with Swachhata V2.2 APIs:
 * 1. POST /sbm/v1/post-complaint (on complaint create)
 * 2. PUT /engineer/v1/complaint-status-update (on assign/reassign/resolve/reject)
 */
@org.springframework.stereotype.Service
@Slf4j
public class SwachhataIntegration {

    public static final String OPERATION_POST = "POST";
    public static final String OPERATION_UPDATE = "UPDATE";

    private static final int SWACHHATA_STATUS_ASSIGNED = 3;
    private static final int SWACHHATA_STATUS_RESOLVED = 4;
    private static final int SWACHHATA_STATUS_REJECTED = 6;

    @Value("${swachhata.integration.enabled:true}")
    private boolean swachhataEnabled;

    @Value("${swachhata.post.complaint.url}")
    private String postComplaintUrl;

    @Value("${swachhata.update.status.url}")
    private String updateStatusUrl;

    @Value("${swachhata.device.os:external}")
    private String deviceOs;

    @Value("${swachhata.api.key}")
    private String apiKey;

    @Value("${egov.mdms.host}")
    private String mdmsHost;

    @Value("${egov.mdms.search.endpoint}")
    private String mdmsEndpoint;

    @Value("${egov.filestore.host}")
    private String filestoreHost;

    @Value("${egov.filestore.url.endpoint}")
    private String filestoreUrlEndpoint;

    @Value("${kafka.topic.store.swachhata.complaint.id:update-swachhata-pgrid}")
    private String updateSwachhataIdTopic;

    @Value("${kafka.topic.store.swachhata.failed.topic:swachhata-failed-records}")
    private String failedSwachhataTopic;

    @Autowired
    private GrievanceService grievanceService;

    @Autowired
    private ServiceRequestRepository serviceRequestRepository;

    @Autowired
    private SwachhataRetryRepository swachhataRetryRepository;

    @Autowired
    private PGRProducer pgrProducer;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @KafkaListener(
            topics = {"${kafka.topics.save.swachhata.service}"},
            groupId = "swachhata-post-consumer-group",
            concurrency = "3"
    )
    public void listenPostComplaint(final HashMap<String, Object> record,
                                    @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        if (!swachhataEnabled) {
            return;
        }
        log.info("[SWACHHATA-POST] Received record from topic [{}]", topic);
        try {
            ServiceRequest serviceRequest = objectMapper.convertValue(record, ServiceRequest.class);
            processPostComplaint(serviceRequest);
        } catch (Exception ex) {
            log.error("[SWACHHATA-POST] Unexpected error processing Kafka record: {}", ex.getMessage(), ex);
        }
    }

    @KafkaListener(
            topics = {"${kafka.topics.update.swachhata.service}"},
            groupId = "swachhata-update-consumer-group",
            concurrency = "3"
    )
    public void listenUpdateStatus(final HashMap<String, Object> record,
                                   @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        if (!swachhataEnabled) {
            return;
        }
        log.info("[SWACHHATA-UPDATE] Received record from topic [{}]", topic);
        try {
            ServiceRequest serviceRequest = objectMapper.convertValue(record, ServiceRequest.class);
            processStatusUpdate(serviceRequest);
        } catch (Exception ex) {
            log.error("[SWACHHATA-UPDATE] Unexpected error processing Kafka record: {}", ex.getMessage(), ex);
        }
    }

    /**
     * Posts a PGR complaint to Swachhata /sbm/v1/post-complaint.
     * Skips cleanly when test tenant, already synced, missing image, or unmapped ULB/category.
     */
    public Map<String, Object> processPostComplaint(ServiceRequest serviceRequest) {
        Map<String, Object> outcome = new LinkedHashMap<>();
        if (serviceRequest == null || serviceRequest.getServices() == null || serviceRequest.getServices().isEmpty()) {
            outcome.put("status", "SKIPPED_EMPTY_SERVICES");
            return outcome;
        }

        Service service = serviceRequest.getServices().get(0);
        String serviceRequestId = service.getServiceRequestId();
        String tenantId = service.getTenantId();
        outcome.put("serviceRequestId", serviceRequestId);
        outcome.put("tenantId", tenantId);

        if (isTestTenant(tenantId)) {
            log.info("[SWACHHATA-POST] Skipping test tenant [{}] for [{}]", tenantId, serviceRequestId);
            outcome.put("status", "SKIPPED_TEST_TENANT");
            return outcome;
        }

        if (StringUtils.isNotBlank(service.getSwachhataComplaintId())) {
            log.info("[SWACHHATA-POST] Swachhata ID [{}] already exists for [{}]. Skipping.",
                    service.getSwachhataComplaintId(), serviceRequestId);
            outcome.put("status", "SKIPPED_ALREADY_HAS_SWACHHATA_ID");
            outcome.put("swachhataComplaintId", service.getSwachhataComplaintId());
            return outcome;
        }

        // Check DB too in case of duplicate/retry messages
        Map<String, Object> dbSummary = swachhataRetryRepository.findServiceRequestSummary(serviceRequestId);
        String dbSwachhataId = dbSummary != null && dbSummary.get("swachhata_complaint_id") != null
                ? String.valueOf(dbSummary.get("swachhata_complaint_id")).trim() : null;
        if (StringUtils.isNotBlank(dbSwachhataId)) {
            log.info("[SWACHHATA-POST] DB already has swachhata_complaint_id [{}] for [{}]. Skipping.",
                    dbSwachhataId, serviceRequestId);
            outcome.put("status", "SKIPPED_ALREADY_HAS_SWACHHATA_ID");
            outcome.put("swachhataComplaintId", dbSwachhataId);
            return outcome;
        }

        // 1. Mandatory image URL check (skip if no image is attached)
        List<String> mediaIds = extractFirstActionMedia(serviceRequest);
        String imageUrl = resolveFirstImageUrl(mediaIds, tenantId);
        if (StringUtils.isBlank(imageUrl)) {
            log.info("[SWACHHATA-POST] No image URL available for [{}]. Skipping Swachhata post.", serviceRequestId);
            outcome.put("status", "SKIPPED_NO_IMAGE");
            return outcome;
        }

        // 2. Fetch active Swachhata vendor_name & access_key from swach_vendor_mapping and category mapping from MDMS
        Map<String, String> credentials = resolveVendorCredentials(tenantId);
        if (credentials == null) {
            log.info("[SWACHHATA-POST] No active vendor mapping in swach_vendor_mapping for tenant [{}]. Skipping [{}].",
                    tenantId, serviceRequestId);
            outcome.put("status", "SKIPPED_NO_ACTIVE_VENDOR_MAPPING");
            return outcome;
        }

        Object mdmsResponse = fetchSwachhataMdms(serviceRequest.getRequestInfo(), tenantId);
        Integer categoryId = mapServiceCodeToCategoryId(service.getServiceCode(), mdmsResponse);
        if (categoryId == null || categoryId <= 0) {
            log.info("[SWACHHATA-POST] ServiceCode [{}] not mapped to Swachhata category. Skipping [{}].",
                    service.getServiceCode(), serviceRequestId);
            outcome.put("status", "SKIPPED_UNMAPPED_CATEGORY");
            return outcome;
        }

        // 3. Resolve citizen mobile and name
        UserResponse userResponse = fetchUserResponse(serviceRequest, service, tenantId);
        String mobileNumber = resolveTenDigitMobile(service, userResponse);
        if (StringUtils.isBlank(mobileNumber)) {
            log.warn("[SWACHHATA-POST] Valid 10-digit mobile number missing for [{}]. Skipping.", serviceRequestId);
            outcome.put("status", "SKIPPED_INVALID_MOBILE");
            return outcome;
        }
        String fullName = resolveCitizenName(service, userResponse);

        // 4. Resolve coordinates and location text
        double[] latLong = resolveLatLong(service);
        String[] locationAndLandmark = resolveLocationAndLandmark(serviceRequest, service, tenantId);
        String complaintLocation = locationAndLandmark[0];
        String complaintLandmark = locationAndLandmark[1];

        Map<String, Object> queryParams = new LinkedHashMap<>();
        queryParams.put("vendor_name", credentials.get("vendor_name"));
        queryParams.put("access_key", credentials.get("access_key"));
        queryParams.put("mobileNumber", mobileNumber);
        queryParams.put("categoryId", categoryId);
        queryParams.put("complaintLatitude", latLong[0]);
        queryParams.put("complaintLongitude", latLong[1]);
        queryParams.put("complaintLocation", complaintLocation);
        queryParams.put("complaintLandmark", complaintLandmark);
        queryParams.put("fullName", fullName);
        queryParams.put("userLatitude", latLong[0]);
        queryParams.put("userLongitude", latLong[1]);
        queryParams.put("userLocation", complaintLocation);
        queryParams.put("deviceOs", deviceOs);
        queryParams.put("file", imageUrl);

        URI requestUri = buildQueryUri(postComplaintUrl, queryParams);
        log.info("[SWACHHATA-POST] Calling post-complaint for serviceRequestId [{}] with file=[{}]",
                serviceRequestId, imageUrl);

        return executePostComplaintCall(serviceRequest, service, requestUri, outcome);
    }

    /**
     * Updates complaint status in Swachhata via PUT /engineer/v1/complaint-status-update.
     * Supports assign/reassign -> 3, resolve -> 4 (requires image), reject -> 6.
     */
    public Map<String, Object> processStatusUpdate(ServiceRequest serviceRequest) {
        Map<String, Object> outcome = new LinkedHashMap<>();
        if (serviceRequest == null || serviceRequest.getServices() == null || serviceRequest.getServices().isEmpty()
                || serviceRequest.getActionInfo() == null || serviceRequest.getActionInfo().isEmpty()) {
            outcome.put("status", "SKIPPED_EMPTY_PAYLOAD");
            return outcome;
        }

        Service service = serviceRequest.getServices().get(0);
        ActionInfo actionInfo = serviceRequest.getActionInfo().get(0);
        String serviceRequestId = service.getServiceRequestId();
        String tenantId = service.getTenantId();
        String action = actionInfo != null ? actionInfo.getAction() : null;

        outcome.put("serviceRequestId", serviceRequestId);
        outcome.put("tenantId", tenantId);
        outcome.put("action", action);

        if (isTestTenant(tenantId)) {
            log.info("[SWACHHATA-UPDATE] Skipping test tenant [{}] for [{}]", tenantId, serviceRequestId);
            outcome.put("status", "SKIPPED_TEST_TENANT");
            return outcome;
        }

        Integer statusId = mapActionToSwachhataStatusId(action);
        if (statusId == null) {
            log.info("[SWACHHATA-UPDATE] Action [{}] does not map to a Swachhata status update. Skipping [{}].",
                    action, serviceRequestId);
            outcome.put("status", "SKIPPED_UNSUPPORTED_ACTION");
            return outcome;
        }

        // 1. Resolve Swachhata generic_id (request body -> DB fallback)
        String genericId = StringUtils.trimToNull(service.getSwachhataComplaintId());
        if (genericId == null) {
            Map<String, Object> dbSummary = swachhataRetryRepository.findServiceRequestSummary(serviceRequestId);
            if (dbSummary != null && dbSummary.get("swachhata_complaint_id") != null) {
                genericId = StringUtils.trimToNull(String.valueOf(dbSummary.get("swachhata_complaint_id")));
            }
        }
        if (genericId == null) {
            log.info("[SWACHHATA-UPDATE] No swachhata_complaint_id found for [{}]. Skipping status update.",
                    serviceRequestId);
            outcome.put("status", "SKIPPED_NO_SWACHHATA_ID");
            return outcome;
        }

        String numericComplaintId = extractNumericComplaintId(genericId);
        if (numericComplaintId == null) {
            log.warn("[SWACHHATA-UPDATE] Unable to parse numeric complaintId from [{}] for [{}].",
                    genericId, serviceRequestId);
            outcome.put("status", "SKIPPED_INVALID_SWACHHATA_ID");
            return outcome;
        }
        outcome.put("swachhataGenericId", genericId);
        outcome.put("swachhataComplaintId", numericComplaintId);

        // 2. Resolve image URL (mandatory when statusId == 4 Resolved)
        List<String> mediaIds = actionInfo != null ? actionInfo.getMedia() : Collections.emptyList();
        String imageUrl = resolveFirstImageUrl(mediaIds, tenantId);
        if (statusId == SWACHHATA_STATUS_RESOLVED && StringUtils.isBlank(imageUrl)) {
            log.info("[SWACHHATA-UPDATE] No resolution image attached for [{}]. Skipping Swachhata resolve.",
                    serviceRequestId);
            outcome.put("status", "SKIPPED_NO_IMAGE_FOR_RESOLVE");
            return outcome;
        }

        // 3. Fetch active Swachhata vendor_name & access_key from swach_vendor_mapping
        Map<String, String> credentials = resolveVendorCredentials(tenantId);
        if (credentials == null) {
            log.info("[SWACHHATA-UPDATE] No active vendor mapping in swach_vendor_mapping for tenant [{}]. Skipping [{}].",
                    tenantId, serviceRequestId);
            outcome.put("status", "SKIPPED_NO_ACTIVE_VENDOR_MAPPING");
            return outcome;
        }

        String description = StringUtils.defaultIfBlank(
                actionInfo != null ? actionInfo.getComment() : null,
                "Complaint status updated to " + StringUtils.defaultString(action));

        Map<String, Object> queryParams = new LinkedHashMap<>();
        queryParams.put("vendor_name", credentials.get("vendor_name"));
        queryParams.put("access_key", credentials.get("access_key"));
        queryParams.put("deviceOs", deviceOs);
        queryParams.put("statusId", statusId);
        queryParams.put("complaintId", numericComplaintId);
        queryParams.put("complaintDescription", description);
        queryParams.put("file", StringUtils.defaultString(imageUrl));
        queryParams.put("apiKey", apiKey);

        URI requestUri = buildQueryUri(updateStatusUrl, queryParams);
        log.info("[SWACHHATA-UPDATE] Calling complaint-status-update for serviceRequestId [{}] with file=[{}]",
                serviceRequestId, StringUtils.defaultString(imageUrl));

        return executeStatusUpdateCall(serviceRequest, serviceRequestId, requestUri, outcome);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> executePostComplaintCall(ServiceRequest serviceRequest, Service service,
                                                         URI requestUri, Map<String, Object> outcome) {
        String serviceRequestId = service.getServiceRequestId();
        try {
            RestTemplate restTemplate = createRestTemplate(10000, 60000);
            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            log.info("[SWACHHATA-POST] Hitting Swachhata POST request for serviceRequestId [{}]: {}",
                    serviceRequestId, requestUri);
            ResponseEntity<String> response = restTemplate.exchange(requestUri, HttpMethod.POST, entity, String.class);
            String responseBody = response.getBody();
            outcome.put("swachhataResponse", responseBody);

            Map<String, Object> parsed = parseJsonMap(responseBody);
            String genericId = extractGenericId(parsed);
            if (StringUtils.isNotBlank(genericId) && isSwachhataSuccess(parsed)) {
                log.info("[SWACHHATA-POST] Created Swachhata complaint generic_id=[{}] for [{}]",
                        genericId, serviceRequestId);
                pushSwachhataIdUpdate(genericId, serviceRequest);
                outcome.put("status", "SUCCESS");
                outcome.put("swachhataComplaintId", genericId);
                return outcome;
            }

            log.error("[SWACHHATA-POST] Swachhata post-complaint failed or missing generic_id for [{}]. Response: {}",
                    serviceRequestId, responseBody);
            pushFailedRecord(OPERATION_POST, serviceRequest, serviceRequestId,
                    "SWACHHATA_GENERIC_ID_MISSING", responseBody);
            outcome.put("status", "FAILED");
            return outcome;
        } catch (HttpStatusCodeException ex) {
            String errBody = ex.getResponseBodyAsString();
            log.error("[SWACHHATA-POST] HTTP {} calling Swachhata for [{}]: {}",
                    ex.getStatusCode(), serviceRequestId, errBody, ex);
            pushFailedRecord(OPERATION_POST, serviceRequest, serviceRequestId, ex.getMessage(), errBody);
            outcome.put("status", "FAILED");
            outcome.put("error", ex.getMessage());
            outcome.put("swachhataResponse", errBody);
            return outcome;
        } catch (Exception ex) {
            log.error("[SWACHHATA-POST] Error calling Swachhata for [{}]: {}",
                    serviceRequestId, ex.getMessage(), ex);
            pushFailedRecord(OPERATION_POST, serviceRequest, serviceRequestId, ex.getMessage(), null);
            outcome.put("status", "FAILED");
            outcome.put("error", ex.getMessage());
            return outcome;
        }
    }

    private Map<String, Object> executeStatusUpdateCall(ServiceRequest serviceRequest, String serviceRequestId,
                                                        URI requestUri, Map<String, Object> outcome) {
        try {
            RestTemplate restTemplate = createRestTemplate(10000, 60000);
            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            log.info("[SWACHHATA-UPDATE] Hitting Swachhata PUT request for serviceRequestId [{}]: {}",
                    serviceRequestId, requestUri);
            ResponseEntity<String> response = restTemplate.exchange(requestUri, HttpMethod.PUT, entity, String.class);
            String responseBody = response.getBody();
            outcome.put("swachhataResponse", responseBody);

            Map<String, Object> parsed = parseJsonMap(responseBody);
            if (isSwachhataSuccess(parsed)) {
                log.info("[SWACHHATA-UPDATE] Swachhata status updated successfully for [{}]. Response: {}",
                        serviceRequestId, responseBody);
                outcome.put("status", "SUCCESS");
                return outcome;
            }

            log.error("[SWACHHATA-UPDATE] Swachhata status update failed for [{}]. Response: {}",
                    serviceRequestId, responseBody);
            pushFailedRecord(OPERATION_UPDATE, serviceRequest, serviceRequestId,
                    "SWACHHATA_STATUS_UPDATE_FAILED", responseBody);
            outcome.put("status", "FAILED");
            return outcome;
        } catch (HttpStatusCodeException ex) {
            String errBody = ex.getResponseBodyAsString();
            // Note: Swachhata V2.2 spec p.7 documents httpCode 422 even with code 2000 on success
            Map<String, Object> parsed = parseJsonMap(errBody);
            if (isSwachhataSuccess(parsed)) {
                log.info("[SWACHHATA-UPDATE] Swachhata returned code 2000 in 422 body for [{}]: {}",
                        serviceRequestId, errBody);
                outcome.put("status", "SUCCESS");
                outcome.put("swachhataResponse", errBody);
                return outcome;
            }
            log.error("[SWACHHATA-UPDATE] HTTP {} updating Swachhata status for [{}]: {}",
                    ex.getStatusCode(), serviceRequestId, errBody, ex);
            pushFailedRecord(OPERATION_UPDATE, serviceRequest, serviceRequestId, ex.getMessage(), errBody);
            outcome.put("status", "FAILED");
            outcome.put("error", ex.getMessage());
            outcome.put("swachhataResponse", errBody);
            return outcome;
        } catch (Exception ex) {
            log.error("[SWACHHATA-UPDATE] Error updating Swachhata status for [{}]: {}",
                    serviceRequestId, ex.getMessage(), ex);
            pushFailedRecord(OPERATION_UPDATE, serviceRequest, serviceRequestId, ex.getMessage(), null);
            outcome.put("status", "FAILED");
            outcome.put("error", ex.getMessage());
            return outcome;
        }
    }

    public void pushSwachhataIdUpdate(String genericId, ServiceRequest serviceRequest) {
        if (StringUtils.isNotBlank(genericId) && serviceRequest != null
                && serviceRequest.getServices() != null && !serviceRequest.getServices().isEmpty()) {
            String reqId = serviceRequest.getServices().get(0).getServiceRequestId();
            serviceRequest.getServices().get(0).setSwachhataComplaintId(genericId.trim());
            pgrProducer.push(updateSwachhataIdTopic, genericId.trim(), serviceRequest);
            log.info("Pushed Swachhata ID [{}] mapping to topic [{}] for serviceRequestId [{}]",
                    genericId, updateSwachhataIdTopic, reqId);
        }
    }

    private void pushFailedRecord(String operation, ServiceRequest serviceRequest,
                                  String serviceRequestId, String error, String responseBody) {
        try {
            Map<String, Object> failedPayload = new HashMap<>();
            failedPayload.put("operation", operation);
            failedPayload.put("serviceRequest", serviceRequest);
            failedPayload.put("error", StringUtils.defaultString(error));
            if (StringUtils.isNotBlank(responseBody)) {
                failedPayload.put("swachhataResponse", responseBody);
            }
            failedPayload.put("status", "FAILED");
            failedPayload.put("timestamp", System.currentTimeMillis());
            pgrProducer.push(failedSwachhataTopic, serviceRequestId, failedPayload);
            log.warn("Pushed failed Swachhata [{}] record to topic [{}] for serviceRequestId [{}]",
                    operation, failedSwachhataTopic, serviceRequestId);
        } catch (Exception e) {
            log.error("Failed to push Swachhata failure record for [{}]: {}", serviceRequestId, e.getMessage(), e);
        }
    }

    private Map<String, String> resolveVendorCredentials(String tenantId) {
        return swachhataRetryRepository.findActiveVendorCredentials(tenantId);
    }

    /**
     * Fetches swachhataCategoryMapping from MDMS under tenant module.
     */
    private Object fetchSwachhataMdms(RequestInfo requestInfo, String tenantId) {
        if (StringUtils.isBlank(tenantId)) {
            return null;
        }
        String stateTenant = extractStateTenant(tenantId);
        RequestInfo effectiveReqInfo = requestInfo != null ? requestInfo : new RequestInfo();

        MasterDetail catMaster = MasterDetail.builder()
                .name(PGRConstants.MDMS_SWACHHATA_CATEGORY_MASTER_NAME)
                .build();

        ModuleDetail moduleDetail = ModuleDetail.builder()
                .moduleName(PGRConstants.MDMS_TENANT_MODULE_NAME)
                .masterDetails(Collections.singletonList(catMaster))
                .build();

        MdmsCriteria mdmsCriteria = MdmsCriteria.builder()
                .tenantId(stateTenant)
                .moduleDetails(Collections.singletonList(moduleDetail))
                .build();

        MdmsCriteriaReq criteriaReq = MdmsCriteriaReq.builder()
                .requestInfo(effectiveReqInfo)
                .mdmsCriteria(mdmsCriteria)
                .build();

        try {
            StringBuilder uri = new StringBuilder(mdmsHost).append(mdmsEndpoint);
            return serviceRequestRepository.fetchResult(uri, criteriaReq);
        } catch (Exception e) {
            log.warn("Error fetching Swachhata MDMS masters for stateTenant [{}]: {}", stateTenant, e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Integer mapServiceCodeToCategoryId(String serviceCode, Object mdmsResponse) {
        if (StringUtils.isBlank(serviceCode) || mdmsResponse == null) {
            return null;
        }
        String normalizedCode = serviceCode.replaceAll("\\s+", "").toLowerCase();
        try {
            List<Map<String, Object>> entries = JsonPath.read(
                    mdmsResponse,
                    "$.MdmsRes." + PGRConstants.MDMS_TENANT_MODULE_NAME + "."
                            + PGRConstants.MDMS_SWACHHATA_CATEGORY_MASTER_NAME);
            if (entries == null) {
                return null;
            }
            for (Map<String, Object> entry : entries) {
                if (entry == null) {
                    continue;
                }
                Object activeObj = entry.get("active");
                if (activeObj instanceof Boolean && !((Boolean) activeObj)) {
                    continue;
                }
                // Support flat schema: { msevaServiceCode, categoryId }
                Integer flatMatch = matchServiceCodeEntry(entry, normalizedCode);
                if (flatMatch != null) {
                    return flatMatch;
                }
                // Support nested schema similar to dgrIntegration: { categories: [ { categoryId, subcategories: [...] } ] }
                Object categoriesObj = entry.get("categories");
                if (categoriesObj instanceof List) {
                    for (Map<String, Object> cat : (List<Map<String, Object>>) categoriesObj) {
                        Integer nestedMatch = matchCategoryBlock(cat, normalizedCode);
                        if (nestedMatch != null) {
                            return nestedMatch;
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Swachhata category mapping lookup failed for serviceCode [{}]: {}", serviceCode, e.getMessage());
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Integer matchCategoryBlock(Map<String, Object> cat, String normalizedCode) {
        if (cat == null) {
            return null;
        }
        Integer direct = matchServiceCodeEntry(cat, normalizedCode);
        if (direct != null) {
            return direct;
        }
        Object subObj = cat.get("subcategories");
        if (subObj instanceof List) {
            Integer parentCatId = parsePositiveInt(firstNonNull(cat.get("categoryId"), cat.get("Category_ID")));
            for (Map<String, Object> sub : (List<Map<String, Object>>) subObj) {
                if (sub == null) {
                    continue;
                }
                String subCode = safeString(firstNonNull(sub.get("msevaServiceCode"), sub.get("serviceCode")))
                        .replaceAll("\\s+", "").toLowerCase();
                if (normalizedCode.equals(subCode)) {
                    Integer subCatId = parsePositiveInt(firstNonNull(sub.get("categoryId"), sub.get("id")));
                    return subCatId != null ? subCatId : parentCatId;
                }
            }
        }
        return null;
    }

    private Integer matchServiceCodeEntry(Map<String, Object> entry, String normalizedCode) {
        String code = safeString(firstNonNull(entry.get("msevaServiceCode"), entry.get("serviceCode")))
                .replaceAll("\\s+", "").toLowerCase();
        if (normalizedCode.equals(code)) {
            return parsePositiveInt(firstNonNull(entry.get("categoryId"), entry.get("swachhataCategoryId")));
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private String resolveFirstImageUrl(List<String> mediaIds, String tenantId) {
        if (mediaIds == null || mediaIds.isEmpty()) {
            return null;
        }
        List<String> fileStoreIdsToResolve = new ArrayList<>();
        for (String id : mediaIds) {
            if (StringUtils.isBlank(id)) {
                continue;
            }
            String trimmed = id.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                return trimmed;
            }
            fileStoreIdsToResolve.add(trimmed);
        }

        if (fileStoreIdsToResolve.isEmpty()) {
            return null;
        }

        String stateTenant = extractStateTenant(tenantId);
        String url = fetchUrlFromFileStore(stateTenant, fileStoreIdsToResolve);
        if (StringUtils.isBlank(url) && StringUtils.isNotBlank(tenantId)
                && !stateTenant.equalsIgnoreCase(tenantId.trim())) {
            url = fetchUrlFromFileStore(tenantId.trim(), fileStoreIdsToResolve);
        }
        return url;
    }

    @SuppressWarnings("unchecked")
    private String fetchUrlFromFileStore(String fsTenantId, List<String> fileStoreIdsToResolve) {
        String joinedIds = String.join(",", fileStoreIdsToResolve);
        String fileStoreApiUrl = filestoreHost + filestoreUrlEndpoint
                + "?tenantId=" + fsTenantId + "&fileStoreIds=" + joinedIds;
        try {
            RestTemplate restTemplate = createRestTemplate(10000, 30000);
            HttpHeaders headers = new HttpHeaders();
            headers.set("Accept", "application/json, text/plain, */*");
            ResponseEntity<Map> fsResponse = restTemplate.exchange(
                    fileStoreApiUrl, HttpMethod.GET, new HttpEntity<>(headers), Map.class);

            Map<String, Object> fsBody = fsResponse.getBody();
            if (fsBody == null) {
                log.warn("[SWACHHATA] FileStore returned null body for url=[{}]", fileStoreApiUrl);
                return null;
            }

            Object fileStoreListObj = fsBody.get("fileStoreIds");
            if (fileStoreListObj instanceof List) {
                for (Map<String, Object> entry : (List<Map<String, Object>>) fileStoreListObj) {
                    if (entry != null && entry.get("url") != null) {
                        String url = extractSingleUrl(String.valueOf(entry.get("url")));
                        if (StringUtils.isNotBlank(url)) {
                            return url;
                        }
                    }
                }
            }

            // Fallback: direct map { fileStoreId: url }
            for (String id : fileStoreIdsToResolve) {
                Object val = fsBody.get(id);
                if (val != null) {
                    String url = extractSingleUrl(String.valueOf(val));
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        return url;
                    }
                }
            }
            log.warn("[SWACHHATA] FileStore returned no URL for url=[{}] body=[{}]", fileStoreApiUrl, fsBody);
        } catch (Exception e) {
            log.warn("[SWACHHATA] Failed to resolve FileStore URL from [{}]: {}", fileStoreApiUrl, e.getMessage());
        }
        return null;
    }

    private UserResponse fetchUserResponse(ServiceRequest serviceRequest, Service service, String tenantId) {
        try {
            String accountId = service.getAccountId();
            Long userId = null;
            if (StringUtils.isNotBlank(accountId) && StringUtils.isNumeric(accountId.trim())) {
                userId = Long.valueOf(accountId.trim());
            } else if (serviceRequest.getRequestInfo() != null
                    && serviceRequest.getRequestInfo().getUserInfo() != null) {
                userId = serviceRequest.getRequestInfo().getUserInfo().getId();
            }
            if (userId != null) {
                String stateTenant = extractStateTenant(tenantId);
                return grievanceService.getUsers(
                        serviceRequest.getRequestInfo(),
                        stateTenant,
                        Collections.singletonList(userId));
            }
        } catch (Exception e) {
            log.warn("Could not fetch user details for tenant [{}]: {}", tenantId, e.getMessage());
        }
        return null;
    }

    private String resolveTenDigitMobile(Service service, UserResponse userResponse) {
        List<String> candidates = new ArrayList<>();
        candidates.add(service.getPhone());
        if (service.getCitizen() != null) {
            candidates.add(service.getCitizen().getMobileNumber());
        }
        if (userResponse != null && userResponse.getUser() != null && !userResponse.getUser().isEmpty()) {
            candidates.add(userResponse.getUser().get(0).getMobileNumber());
        }
        for (String raw : candidates) {
            if (StringUtils.isBlank(raw)) {
                continue;
            }
            String digits = raw.replaceAll("[^0-9]", "");
            if (digits.length() > 10) {
                digits = digits.substring(digits.length() - 10);
            }
            if (digits.length() == 10) {
                return digits;
            }
        }
        return null;
    }

    private String resolveCitizenName(Service service, UserResponse userResponse) {
        String userApiName = (userResponse != null && userResponse.getUser() != null
                && !userResponse.getUser().isEmpty())
                ? userResponse.getUser().get(0).getName() : null;
        String citizenObjName = service.getCitizen() != null ? service.getCitizen().getName() : null;
        return firstNonBlank(service.getFirstName(), citizenObjName, userApiName, PGRConstants.ROLE_NAME_CITIZEN);
    }

    private double[] resolveLatLong(Service service) {
        Double lat = service.getLat();
        Double lon = service.getLongitutde();
        Address addr = service.getAddressDetail();
        if (lat == null && addr != null) {
            lat = addr.getLatitude();
        }
        if (lon == null && addr != null) {
            lon = addr.getLongitude();
        }
        return new double[]{lat != null ? lat : 0.0d, lon != null ? lon : 0.0d};
    }

    private String[] resolveLocationAndLandmark(ServiceRequest serviceRequest, Service service, String tenantId) {
        Address addr = service.getAddressDetail();
        String houseNo = addr != null ? safeString(addr.getHouseNoAndStreetName()) : "";
        String city = addr != null ? safeString(addr.getCity()) : "";
        String landmark = firstNonBlank(addr != null ? addr.getLandmark() : null, service.getLandmark());

        String cityFromTenant = extractCityDisplayName(tenantId);
        if (StringUtils.isBlank(city)) {
            city = cityFromTenant;
        }

        String mohallaName = "";
        if (addr != null && StringUtils.isNotBlank(addr.getMohalla())) {
            List<String> mohallaCodes = Arrays.stream(addr.getMohalla().split(","))
                    .map(String::trim)
                    .filter(StringUtils::isNotEmpty)
                    .collect(Collectors.toList());
            if (!mohallaCodes.isEmpty()) {
                String addrTenant = StringUtils.defaultIfBlank(addr.getTenantId(), tenantId);
                Map<String, String> mohallaMap = grievanceService.getMohallNames(
                        serviceRequest.getRequestInfo(),
                        addrTenant,
                        mohallaCodes,
                        PGRConstants.LOCATION__BOUNDARY_HIERARCHYTYPE_ADMIN,
                        PGRConstants.LOCATION__BOUNDARY_BOUNDARYTYPE_LOCALITY);
                mohallaName = mohallaCodes.stream()
                        .map(code -> mohallaMap.getOrDefault(code, code))
                        .collect(Collectors.joining(", "));
            }
        }

        List<String> parts = new ArrayList<>();
        if (StringUtils.isNotBlank(houseNo)) {
            parts.add(houseNo);
        }
        if (StringUtils.isNotBlank(mohallaName)) {
            parts.add(mohallaName);
        }
        if (StringUtils.isNotBlank(city)) {
            parts.add(city);
        }
        if (StringUtils.isNotBlank(landmark)) {
            parts.add(landmark);
        }

        String fullLocation = !parts.isEmpty()
                ? String.join(", ", parts)
                : firstNonBlank(service.getAddress(), cityFromTenant, PGRConstants.DEFAULT_ADDRESS);

        String resolvedLandmark = firstNonBlank(landmark, mohallaName, city, PGRConstants.DEFAULT_ADDRESS);
        return new String[]{fullLocation, resolvedLandmark};
    }

    public static Integer mapActionToSwachhataStatusId(String action) {
        if (StringUtils.isBlank(action)) {
            return null;
        }
        String normalized = action.trim().toLowerCase();
        if (WorkFlowConfigs.ACTION_ASSIGN.equals(normalized)
                || WorkFlowConfigs.ACTION_REASSIGN.equals(normalized)) {
            return SWACHHATA_STATUS_ASSIGNED;
        }
        if (WorkFlowConfigs.ACTION_RESOLVE.equals(normalized)) {
            return SWACHHATA_STATUS_RESOLVED;
        }
        if (WorkFlowConfigs.ACTION_REJECT.equals(normalized)) {
            return SWACHHATA_STATUS_REJECTED;
        }
        return null;
    }

    /**
     * Extracts numeric complaintId after 'C' from Swachhata generic_id (e.g. W03000C28597596 -> 28597596).
     */
    public static String extractNumericComplaintId(String genericId) {
        if (StringUtils.isBlank(genericId)) {
            return null;
        }
        String trimmed = genericId.trim();
        int idx = Math.max(trimmed.lastIndexOf('C'), trimmed.lastIndexOf('c'));
        String candidate = idx >= 0 && idx + 1 < trimmed.length()
                ? trimmed.substring(idx + 1).trim()
                : trimmed;
        return StringUtils.isNumeric(candidate) ? candidate : null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonMap(String json) {
        if (StringUtils.isBlank(json)) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    @SuppressWarnings("unchecked")
    private String extractGenericId(Map<String, Object> parsed) {
        if (parsed == null || parsed.isEmpty()) {
            return null;
        }
        Object complaintObj = parsed.get("complaint");
        if (complaintObj instanceof Map) {
            Object genericId = ((Map<String, Object>) complaintObj).get("generic_id");
            if (genericId != null && StringUtils.isNotBlank(String.valueOf(genericId))) {
                return String.valueOf(genericId).trim();
            }
        }
        return null;
    }

    private boolean isSwachhataSuccess(Map<String, Object> parsed) {
        if (parsed == null || parsed.isEmpty()) {
            return false;
        }
        Object errorsObj = parsed.get("errors");
        if (errorsObj instanceof List && !((List<?>) errorsObj).isEmpty()) {
            return false;
        }
        Object codeObj = parsed.get("code");
        if (codeObj instanceof Number) {
            int code = ((Number) codeObj).intValue();
            return code == 2000 || code == 2001;
        }
        Object httpCodeObj = parsed.get("httpCode");
        if (httpCodeObj instanceof Number) {
            int httpCode = ((Number) httpCodeObj).intValue();
            return httpCode == 200 || httpCode == 201;
        }
        return false;
    }

    private List<String> extractFirstActionMedia(ServiceRequest serviceRequest) {
        if (serviceRequest.getActionInfo() == null || serviceRequest.getActionInfo().isEmpty()
                || serviceRequest.getActionInfo().get(0) == null) {
            return Collections.emptyList();
        }
        List<String> media = serviceRequest.getActionInfo().get(0).getMedia();
        return media != null ? media : Collections.emptyList();
    }

    private boolean isTestTenant(String tenantId) {
        return StringUtils.isNotBlank(tenantId) && PGRConstants.TEST_TENANT.equalsIgnoreCase(tenantId.trim());
    }

    private String extractStateTenant(String tenantId) {
        if (StringUtils.isBlank(tenantId)) {
            return "pb";
        }
        String trimmed = tenantId.trim();
        if (trimmed.contains(".")) {
            String[] parts = trimmed.split("\\.");
            return parts.length > 0 && StringUtils.isNotBlank(parts[0]) ? parts[0] : trimmed;
        }
        return trimmed;
    }

    private String extractCityDisplayName(String tenantId) {
        if (StringUtils.isBlank(tenantId)) {
            return "";
        }
        String trimmed = tenantId.trim();
        int dotIdx = trimmed.lastIndexOf('.');
        String raw = dotIdx >= 0 && dotIdx + 1 < trimmed.length() ? trimmed.substring(dotIdx + 1) : trimmed;
        return raw.length() > 1
                ? raw.substring(0, 1).toUpperCase() + raw.substring(1).toLowerCase()
                : raw.toUpperCase();
    }

    protected URI buildQueryUri(String baseUrl, Map<String, Object> queryParams) {
        StringBuilder sb = new StringBuilder(baseUrl);
        if (queryParams != null && !queryParams.isEmpty()) {
            sb.append(baseUrl.contains("?") ? "&" : "?");
            boolean first = true;
            for (Map.Entry<String, Object> entry : queryParams.entrySet()) {
                if (!first) {
                    sb.append('&');
                }
                first = false;
                sb.append(urlEncode(entry.getKey()))
                  .append('=')
                  .append(urlEncode(entry.getValue() != null ? String.valueOf(entry.getValue()) : ""));
            }
        }
        return URI.create(sb.toString());
    }

    private String urlEncode(String value) {
        try {
            return URLEncoder.encode(StringUtils.defaultString(value), StandardCharsets.UTF_8.name())
                    .replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 encoding not supported", e);
        }
    }

    private String extractSingleUrl(String rawUrl) {
        if (StringUtils.isBlank(rawUrl)) {
            return "";
        }
        String trimmed = rawUrl.trim();
        if ("null".equalsIgnoreCase(trimmed)) {
            return "";
        }
        int nextUrlIdx = trimmed.indexOf(",http");
        if (nextUrlIdx > 0) {
            return trimmed.substring(0, nextUrlIdx).trim();
        }
        return trimmed;
    }

    protected RestTemplate createRestTemplate(int connectTimeoutMs, int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        return new RestTemplate(factory);
    }

    private Integer parsePositiveInt(Object val) {
        if (val == null) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(String.valueOf(val).trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Object firstNonNull(Object a, Object b) {
        return a != null ? a : b;
    }

    private String safeString(Object obj) {
        return obj != null ? String.valueOf(obj).trim() : "";
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (StringUtils.isNotBlank(v)) {
                return v.trim();
            }
        }
        return "";
    }
}
