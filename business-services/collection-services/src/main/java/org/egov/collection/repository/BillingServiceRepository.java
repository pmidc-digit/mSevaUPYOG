package org.egov.collection.repository;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.collection.config.ApplicationProperties;
import org.egov.collection.web.contract.Bill;
import org.egov.collection.web.contract.BillRequest;
import org.egov.collection.web.contract.BillResponse;
import org.egov.collection.web.contract.factory.RequestInfoWrapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.egov.tracer.model.ServiceCallException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.egov.collection.web.contract.BillList;
import org.egov.collection.web.contract.CancelBillCriteria;

import static java.util.Objects.isNull;

@Service
@Slf4j
public class BillingServiceRepository {
    @Autowired
    private RestTemplate restTemplate;
    @Autowired
    private ApplicationProperties applicationProperties;

    public BillResponse getApportionListFromBillingService(RequestInfo requestInfo, Bill apportionBill) {
        log.info("Apportion Paid Amount in Billing Service");
        StringBuilder uriForApportion = new StringBuilder();
        uriForApportion
                .append(applicationProperties.getBillingServiceHostName())
                .append(applicationProperties.getBillingServiceApportion());
        //.append("&tenantId=").append(apportionBill.getTenantId());
        log.info("URI For Apportioning Paid Amount in Billing Service: "
                + uriForApportion.toString());
        BillRequest billRequest = new BillRequest();
        billRequest.setRequestInfo(requestInfo);
        billRequest.getBills().add(apportionBill);
        try {
            BillResponse response = restTemplate.postForObject(uriForApportion.toString(),
                    billRequest, BillResponse.class);

            if (!isNull(response.getBill()) && !isNull(response.getBill().get(0).getBillDetails()) && !response
                    .getBill().get(0).getBillDetails().isEmpty())
                return response;
            else
                throw new CustomException("APPORTION_FAILED", "Apportioning from billing service failed");

        } catch (RestClientException e) {
            log.error("Error while apportioning paid amount from billing service. ", e);
            throw new CustomException("APPORTION_FAILED", "Apportioning from billing service failed");
        }
    }


    public List<Bill> fetchBill(RequestInfo requestInfo, String tenantId, List<String> billIds) {
        MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add("tenantId", tenantId);
        queryParams.add("billId", StringUtils.join(billIds,","));

        String uri = UriComponentsBuilder
                .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                .path(applicationProperties.getSearchBill())
                .queryParams(queryParams)
                .build()
                .toUriString();

        RequestInfoWrapper wrapper = new RequestInfoWrapper(requestInfo);

        try {
            BillResponse response = restTemplate.postForObject(uri, wrapper, BillResponse.class);
            return response.getBill();
        } catch (HttpClientErrorException e) {
            log.error("Unable to fetch bill for Bill ID: {} in tenant {}", billIds, tenantId, e);
            throw new ServiceCallException(e.getResponseBodyAsString());
        } catch (Exception e) {
            log.error("Unable to fetch bill for Bill ID: {} in tenant {}", billIds, tenantId, e);
            throw new CustomException("BILLING_SERVICE_ERROR", "Failed to fetch bill, unknown error occurred");
        }
    }

    public List<Bill> searchBills(RequestInfo requestInfo, String tenantId, String consumerCode, String service, String status) {
        MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add("tenantId", tenantId);
        if (consumerCode != null) queryParams.add("consumerCode", consumerCode);
        if (service != null) queryParams.add("service", service);
        if (status != null) queryParams.add("status", status);

        String uri = UriComponentsBuilder
                .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                .path(applicationProperties.getSearchBill())
                .queryParams(queryParams)
                .build()
                .toUriString();

        RequestInfoWrapper wrapper = new RequestInfoWrapper(requestInfo);

        try {
            BillResponse response = restTemplate.postForObject(uri, wrapper, BillResponse.class);
            return (response != null && response.getBill() != null) ? response.getBill() : Collections.emptyList();
        } catch (Exception e) {
            log.error("Unable to search bills in tenant {} for consumerCode {}", tenantId, consumerCode, e);
            return Collections.emptyList();
        }
    }

    public void cancelBill(RequestInfo requestInfo, String tenantId, String consumerCode, String businessService) {
        String uri = UriComponentsBuilder
                .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                .path(applicationProperties.getBillingServiceCancelBill())
                .build()
                .toUriString();

        BillList billList = BillList.builder()
                .consumerCode(consumerCode)
                .businessService(businessService)
                .build();

        CancelBillCriteria cancelBillCriteria = CancelBillCriteria.builder()
                .requestInfo(requestInfo)
                .tenantId(tenantId)
                .billList(Collections.singletonList(billList))
                .build();

        try {
            restTemplate.postForObject(uri, cancelBillCriteria, Object.class);
            log.info("Bill cancelled successfully in billing-service for consumerCode: {} in tenant: {}", consumerCode, tenantId);
        } catch (Exception e) {
            log.error("Error while cancelling bill in billing-service for consumerCode: {} in tenant: {}", consumerCode, tenantId, e);
        }
    }

    public void reactivateBill(RequestInfo requestInfo, String billId) {
        String uri = UriComponentsBuilder
                .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                .path(applicationProperties.getBillingServiceReactivateBill())
                .queryParam("billId", billId)
                .build()
                .toUriString();

        RequestInfoWrapper wrapper = new RequestInfoWrapper(requestInfo);

        try {
            restTemplate.postForObject(uri, wrapper, Object.class);
            log.info("Bill {} reactivated successfully in billing-service", billId);
        } catch (Exception e) {
            log.error("Error while reactivating bill {} in billing-service", billId, e);
        }
    }

    @SuppressWarnings("unchecked")
    public List<String> fetchFailedBackUpdatePaymentIds(RequestInfo requestInfo, Integer limit, Integer maxRetries,
            Long fromTime, Long toTime) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                .path(applicationProperties.getBillingServiceFailedBackUpdates());

        if (limit != null) {
            builder.queryParam("limit", limit);
        }
        if (maxRetries != null) {
            builder.queryParam("maxRetries", maxRetries);
        }
        if (fromTime != null) {
            builder.queryParam("fromTime", fromTime);
        }
        if (toTime != null) {
            builder.queryParam("toTime", toTime);
        }

        String uri = builder.build().toUriString();
        RequestInfoWrapper wrapper = new RequestInfoWrapper(requestInfo);

        try {
            Map<String, Object> response = restTemplate.postForObject(uri, wrapper, Map.class);
            if (response != null && response.get("paymentIds") instanceof List) {
                return (List<String>) response.get("paymentIds");
            }
        } catch (Exception e) {
            log.warn("Error fetching failed backupdate paymentIds from billing-service: {}", e.getMessage());
        }
        return Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    public List<String> fetchUnsettledPaidBillIds(RequestInfo requestInfo, Integer limit, Long fromTime, Long toTime,
            String tenantId, String businessService) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                .path(applicationProperties.getBillingServiceUnsettledPaidBills());

        if (limit != null) {
            builder.queryParam("limit", limit);
        }
        if (fromTime != null) {
            builder.queryParam("fromTime", fromTime);
        }
        if (toTime != null) {
            builder.queryParam("toTime", toTime);
        }
        if (StringUtils.isNotBlank(tenantId)) {
            builder.queryParam("tenantId", tenantId);
        }
        if (StringUtils.isNotBlank(businessService)) {
            builder.queryParam("businessService", businessService);
        }

        String uri = builder.build().toUriString();
        RequestInfoWrapper wrapper = new RequestInfoWrapper(requestInfo);

        try {
            Map<String, Object> response = restTemplate.postForObject(uri, wrapper, Map.class);
            if (response != null && response.get("billIds") instanceof List) {
                return (List<String>) response.get("billIds");
            }
        } catch (Exception e) {
            log.warn("Error fetching unsettled PAID billIds from billing-service: {}", e.getMessage());
        }
        return Collections.emptyList();
    }

    public List<DemandDTO> fetchDemandsByIds(RequestInfo requestInfo, String tenantId, Set<String> demandIds) {
        if (StringUtils.isBlank(tenantId) || CollectionUtils.isEmpty(demandIds)) {
            return Collections.emptyList();
        }
        List<String> allIds = new ArrayList<>(demandIds);
        List<DemandDTO> result = new ArrayList<>();
        RequestInfoWrapper wrapper = new RequestInfoWrapper(requestInfo);

        for (int start = 0; start < allIds.size(); start += 200) {
            List<String> chunk = allIds.subList(start, Math.min(start + 200, allIds.size()));
            String uri = UriComponentsBuilder
                    .fromHttpUrl(applicationProperties.getBillingServiceHostName())
                    .path(applicationProperties.getBillingServiceDemandSearch())
                    .queryParam("tenantId", tenantId)
                    .queryParam("demandId", StringUtils.join(chunk, ","))
                    .build()
                    .toUriString();
            try {
                DemandSearchResponse response = restTemplate.postForObject(uri, wrapper, DemandSearchResponse.class);
                if (response != null && !CollectionUtils.isEmpty(response.getDemands())) {
                    result.addAll(response.getDemands());
                }
            } catch (Exception e) {
                log.error("Unable to fetch demands from billing-service for tenant {} and demandIds {}",
                        tenantId, chunk, e);
                throw new CustomException("BILLING_DEMAND_SEARCH_ERROR",
                        "Failed to verify demands in billing-service: " + e.getMessage());
            }
        }
        return result;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DemandSearchResponse {
        @JsonProperty("Demands")
        private List<DemandDTO> demands;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DemandDTO {
        private String id;
        private String tenantId;
        private String consumerCode;
        private String businessService;
        private String status;
        private Boolean isPaymentCompleted;
        private List<DemandDetailDTO> demandDetails;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DemandDetailDTO {
        private String id;
        private String demandId;
        private String taxHeadMasterCode;
        private BigDecimal taxAmount;
        private BigDecimal collectionAmount;
    }
}
