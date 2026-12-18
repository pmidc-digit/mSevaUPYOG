package org.egov.wf.web.controllers;

import lombok.RequiredArgsConstructor;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.response.ResponseInfo;
import org.egov.wf.service.AutoJumpConfigService;
import org.egov.wf.util.ResponseInfoFactory;
import org.egov.wf.web.models.AutoJumpConfig;
import org.egov.wf.web.models.AutoJumpConfigRequest;
import org.egov.wf.web.models.AutoJumpConfigResponse;
import org.egov.wf.web.models.AutoJumpConfigSearchCriteria;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/egov-wf/auto-jump-config")
@RequiredArgsConstructor
public class AutoJumpConfigController {

    private final AutoJumpConfigService service;
    private final ResponseInfoFactory responseInfoFactory;

    @PostMapping("/_create")
    public ResponseEntity<AutoJumpConfigResponse> create(@Valid @RequestBody AutoJumpConfigRequest request) {
        List<AutoJumpConfig> configs = service.create(request);
        ResponseInfo responseInfo = responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true);
        AutoJumpConfigResponse response = AutoJumpConfigResponse.builder()
                .responseInfo(responseInfo)
                .autoJumpConfigs(configs)
                .build();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PostMapping("/_update")
    public ResponseEntity<AutoJumpConfigResponse> update(@Valid @RequestBody AutoJumpConfigRequest request) {
        List<AutoJumpConfig> configs = service.update(request);
        ResponseInfo responseInfo = responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true);
        AutoJumpConfigResponse response = AutoJumpConfigResponse.builder()
                .responseInfo(responseInfo)
                .autoJumpConfigs(configs)
                .build();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PostMapping("/_search")
    public ResponseEntity<AutoJumpConfigResponse> search(
            @Valid @RequestBody RequestInfo requestInfo,
            @ModelAttribute AutoJumpConfigSearchCriteria criteria) {
        List<AutoJumpConfig> configs = service.search(criteria);
        ResponseInfo responseInfo = responseInfoFactory.createResponseInfoFromRequestInfo(requestInfo, true);
        AutoJumpConfigResponse response = AutoJumpConfigResponse.builder()
                .responseInfo(responseInfo)
                .autoJumpConfigs(configs)
                .build();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }
}