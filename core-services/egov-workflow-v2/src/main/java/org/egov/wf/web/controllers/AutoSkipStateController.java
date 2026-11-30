package org.egov.wf.web.controllers;

import org.egov.wf.service.AutoSkipStateService;
import org.egov.wf.util.ResponseInfoFactory;
import org.egov.wf.web.models.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/egov-wf")
public class AutoSkipStateController {

    private final AutoSkipStateService autoSkipStateService;
    private final ResponseInfoFactory responseInfoFactory;

    @Autowired
    public AutoSkipStateController(AutoSkipStateService autoSkipStateService,
                                   ResponseInfoFactory responseInfoFactory) {
        this.autoSkipStateService = autoSkipStateService;
        this.responseInfoFactory = responseInfoFactory;
    }

    /**
     * Creates new AutoSkipState records
     * @param request The create request containing AutoSkipStates list and RequestInfo
     * @return The created AutoSkipState objects wrapped in a response
     */
    @RequestMapping(value = "/auto-skip-state/_create", method = RequestMethod.POST)
    public ResponseEntity<AutoSkipStateResponse> create(@Valid @RequestBody AutoSkipStateRequest request) {
        List<AutoSkipState> autoSkipStates = autoSkipStateService.create(request);
        AutoSkipStateResponse response = AutoSkipStateResponse.builder()
                .autoSkipStates(autoSkipStates)
                .responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true))
                .build();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    /**
     * Updates existing AutoSkipState records
     * @param request The update request containing AutoSkipStates list and RequestInfo
     * @return The updated AutoSkipState objects wrapped in a response
     */
    @RequestMapping(value = "/auto-skip-state/_update", method = RequestMethod.POST)
    public ResponseEntity<AutoSkipStateResponse> update(@Valid @RequestBody AutoSkipStateRequest request) {
        List<AutoSkipState> autoSkipStates = autoSkipStateService.update(request);
        AutoSkipStateResponse response = AutoSkipStateResponse.builder()
                .autoSkipStates(autoSkipStates)
                .responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true))
                .build();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    /**
     * Searches AutoSkipState records based on the criteria provided in the request body.
     * Supports filtering by: ids, tenantId, businessServices, states, isActive, comment.
     *
     * @param searchCriteria   Search filters (all non-audit columns)
     * @param requestInfoWrapper The requestInfoWrapper containing RequestInfo
     * @return Matching AutoSkipState records wrapped in a response
     */
    @RequestMapping(value = "/auto-skip-state/_search", method = RequestMethod.POST)
    public ResponseEntity<AutoSkipStateResponse> search(
            @Valid @ModelAttribute AutoSkipStateSearchCriteria searchCriteria,
            @Valid @RequestBody RequestInfoWrapper requestInfoWrapper) {

        List<AutoSkipState> autoSkipStates = autoSkipStateService.search(searchCriteria);
        AutoSkipStateResponse response = AutoSkipStateResponse.builder()
                .autoSkipStates(autoSkipStates)
                .responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(
                        requestInfoWrapper.getRequestInfo(), true))
                .build();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }
}
