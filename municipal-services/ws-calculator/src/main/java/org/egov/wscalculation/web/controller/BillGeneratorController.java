package org.egov.wscalculation.web.controller;

import java.util.ArrayList;
import java.util.List;

import javax.validation.Valid;

import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.wscalculation.repository.WSCalculationDao;
import org.egov.wscalculation.service.BillGeneratorService;
import org.egov.wscalculation.util.ResponseInfoFactory;
import org.egov.wscalculation.validator.BillGenerationValidator;
import org.egov.wscalculation.web.models.BillGenerationReq;
import org.egov.wscalculation.web.models.BillGenerationSearchCriteria;
import org.egov.wscalculation.web.models.BillScheduler;
import org.egov.wscalculation.web.models.BillSchedulerResponse;
import org.egov.wscalculation.web.models.BillSchedulerStatusResponse;
import org.egov.wscalculation.web.models.BillSchedulerStatusSearchCriteria;
import org.egov.wscalculation.web.models.BillSchedulerStatusSummary;
import org.egov.wscalculation.web.models.RequestInfoWrapper;
import org.jsoup.helper.StringUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Getter
@Setter
@Builder
@RestController
@RequestMapping("/watercharges")
@Slf4j
public class BillGeneratorController {

	@Autowired
	private final ResponseInfoFactory responseInfoFactory;

	@Autowired
	private BillGeneratorService billGeneratorService;


	@Autowired
	private WSCalculationDao waterCalculatorDao;

	@PostMapping("/scheduler/_create")
	public ResponseEntity<BillSchedulerResponse> billSchedulerCreate(
			@Valid @RequestBody BillGenerationReq billGenerationReq) {

		BillSchedulerResponse response=new BillSchedulerResponse();
		
		 response = BillSchedulerResponse.builder().billSchedulers( billGeneratorService.bulkbillgeneration(billGenerationReq) )
				.responseInfo(
						responseInfoFactory.createResponseInfoFromRequestInfo(billGenerationReq.getRequestInfo(), true))
				.build();
		return new ResponseEntity<>(response, HttpStatus.CREATED);
	}

	@PostMapping("/scheduler/_search")
	public ResponseEntity<BillSchedulerResponse> billSchedulerSearch(
			@Valid @RequestBody RequestInfoWrapper requestInfoWrapper,
			@Valid @ModelAttribute BillGenerationSearchCriteria criteria) {
		List<BillScheduler> billSchedulers = billGeneratorService.getBillGenerationDetails(criteria);
		BillSchedulerResponse response = BillSchedulerResponse.builder().billSchedulers(billSchedulers).responseInfo(
				responseInfoFactory.createResponseInfoFromRequestInfo(requestInfoWrapper.getRequestInfo(), true))
				.build();
		return new ResponseEntity<>(response, HttpStatus.OK);
	}

	/**
	 * Searches the latest bill scheduler entries (default 10) with connection status counts.
	 *
	 * @param requestInfoWrapper optional DIGIT request info wrapper
	 * @param criteria           search filters and optional limit
	 * @return scheduler status summary response
	 */
	@PostMapping("/scheduler/_statusSearch")
	public ResponseEntity<BillSchedulerStatusResponse> billSchedulerStatusSearch(
			@Valid @RequestBody(required = false) RequestInfoWrapper requestInfoWrapper,
			@Valid @ModelAttribute BillSchedulerStatusSearchCriteria criteria) {
		List<BillSchedulerStatusSummary> summaries = billGeneratorService.getBillSchedulerStatusSummary(criteria);
		RequestInfo requestInfo = requestInfoWrapper != null ? requestInfoWrapper.getRequestInfo() : null;
		BillSchedulerStatusResponse response = BillSchedulerStatusResponse.builder()
				.billSchedulerStatuses(summaries)
				.responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(requestInfo, true))
				.build();
		return new ResponseEntity<>(response, HttpStatus.OK);
	}
}
