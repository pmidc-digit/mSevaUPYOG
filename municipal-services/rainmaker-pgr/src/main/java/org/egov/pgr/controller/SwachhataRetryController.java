package org.egov.pgr.controller;

import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.pgr.contract.SwachhataRetryRequest;
import org.egov.pgr.service.SwachhataRetryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * SwachhataRetryController - Retry and monitoring endpoints for Swachhata V2.2 integration:
 *
 * 1. POST /v1/swachhata/process-failed-topic
 * 2. POST /v1/swachhata/retry-by-ids
 * 3. GET  /v1/swachhata/failed-topic-status
 * 4. POST /v1/swachhata/retry-pending
 */
@Controller
@RequestMapping(value = "/v1/swachhata/")
@Slf4j
public class SwachhataRetryController {

    @Autowired
    private SwachhataRetryService swachhataRetryService;

    @PostMapping(value = {"process-failed-topic", "retry-from-topic", "retry-failed"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> processFailedTopic(
            @RequestBody(required = false) SwachhataRetryRequest retryRequest,
            @RequestParam(value = "limit", required = false, defaultValue = "100") Integer limit,
            @RequestParam(value = "fromBeginning", required = false, defaultValue = "false") Boolean fromBeginning) {

        log.info("Swachhata process-failed-topic endpoint triggered (limit={}, fromBeginning={})", limit, fromBeginning);

        RequestInfo requestInfo = (retryRequest != null) ? retryRequest.getRequestInfo() : null;
        Integer effectiveLimit = (retryRequest != null && retryRequest.getLimit() != null)
                ? retryRequest.getLimit() : limit;
        Boolean effectiveFromBeginning = (retryRequest != null && retryRequest.getFromBeginning() != null)
                ? retryRequest.getFromBeginning() : fromBeginning;

        Map<String, Object> result = swachhataRetryService.processFailedTopicRecords(
                requestInfo, effectiveLimit, effectiveFromBeginning);
        return new ResponseEntity<>(result, HttpStatus.OK);
    }

    @PostMapping("retry-by-ids")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> retryByServiceRequestIds(
            @RequestBody(required = false) SwachhataRetryRequest retryRequest,
            @RequestParam(value = "serviceRequestIds", required = false) String serviceRequestIdsParam) {

        log.info("Swachhata retry-by-ids endpoint triggered with serviceRequestIdsParam={}", serviceRequestIdsParam);

        RequestInfo requestInfo = (retryRequest != null) ? retryRequest.getRequestInfo() : null;
        List<String> idList = new ArrayList<>();

        if (serviceRequestIdsParam != null && !serviceRequestIdsParam.trim().isEmpty()) {
            for (String s : serviceRequestIdsParam.split(",")) {
                if (s != null && !s.trim().isEmpty()) {
                    idList.add(s.trim());
                }
            }
        }

        if (idList.isEmpty() && retryRequest != null && retryRequest.getServiceRequestIds() != null) {
            idList.addAll(retryRequest.getServiceRequestIds().stream()
                    .filter(s -> s != null && !s.trim().isEmpty())
                    .map(String::trim)
                    .collect(Collectors.toList()));
        }

        if (idList.isEmpty()) {
            Map<String, Object> errResponse = new HashMap<>();
            errResponse.put("error", "No serviceRequestIds provided. Pass ?serviceRequestIds=ID1,ID2 or in JSON body.");
            return new ResponseEntity<>(errResponse, HttpStatus.BAD_REQUEST);
        }

        Map<String, Object> result = swachhataRetryService.retryByServiceRequestIds(requestInfo, idList);
        return new ResponseEntity<>(result, HttpStatus.OK);
    }

    @GetMapping("failed-topic-status")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getFailedTopicStatus() {
        return new ResponseEntity<>(swachhataRetryService.getFailedTopicStatus(), HttpStatus.OK);
    }

    @PostMapping("retry-pending")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> retryPendingFromDb(
            @RequestBody(required = false) SwachhataRetryRequest retryRequest,
            @RequestParam(value = "tenantId", required = false) String tenantIdParam,
            @RequestParam(value = "fromDate", required = false) Long fromDateParam,
            @RequestParam(value = "limit", required = false, defaultValue = "50") Integer limitParam,
            @RequestParam(value = "offset", required = false, defaultValue = "0") Integer offsetParam) {

        log.info("Swachhata retry-pending endpoint triggered (tenantId={}, fromDate={}, limit={}, offset={})",
                tenantIdParam, fromDateParam, limitParam, offsetParam);

        RequestInfo requestInfo = (retryRequest != null) ? retryRequest.getRequestInfo() : null;
        String tenantId = (retryRequest != null && retryRequest.getTenantId() != null)
                ? retryRequest.getTenantId() : tenantIdParam;
        Long fromDate = (retryRequest != null && retryRequest.getFromDate() != null)
                ? retryRequest.getFromDate() : fromDateParam;
        Integer limit = (retryRequest != null && retryRequest.getLimit() != null)
                ? retryRequest.getLimit() : limitParam;
        Integer offset = (retryRequest != null && retryRequest.getOffset() != null)
                ? retryRequest.getOffset() : offsetParam;

        Map<String, Object> result = swachhataRetryService.retryPendingFromDb(
                requestInfo, tenantId, fromDate, limit, offset);
        return new ResponseEntity<>(result, HttpStatus.OK);
    }
}
