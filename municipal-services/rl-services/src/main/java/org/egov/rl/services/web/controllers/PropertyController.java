package org.egov.rl.services.web.controllers;

import java.util.List;

import javax.validation.Valid;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.response.ResponseInfo;
import org.egov.rl.services.models.PropertyReportSearchRequest;
import org.egov.rl.services.models.PropertyReportSearchResponse;
import org.egov.rl.services.models.PropertyRequest;
import org.egov.rl.services.models.PropertyResponse;
import org.egov.rl.services.models.PropertySearchCriteria;
import org.egov.rl.services.models.PropertySearchRequest;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.service.PropertyService;
import org.egov.rl.services.service.SearchPropertyService;
import org.egov.rl.services.util.ResponseInfoFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

import lombok.extern.slf4j.Slf4j;

@Controller
@RequestMapping("/property")
@Slf4j
public class PropertyController {

	@Autowired
	private SearchPropertyService searchPropertyService;

	@Autowired
	private PropertyService propertyService;

	@Autowired
	private ResponseInfoFactory responseInfoFactory;

	@PostMapping("/_report")
	public ResponseEntity<PropertyReportSearchResponse> vacantProperty(
			@RequestBody PropertyReportSearchRequest propertyReportSearchRequest) {
		ResponseInfo resInfo = responseInfoFactory
				.createResponseInfoFromRequestInfo(propertyReportSearchRequest.getRequestInfo(), true);
		Object propertyList = searchPropertyService.propertyListSearch(propertyReportSearchRequest);
		PropertyReportSearchResponse response = PropertyReportSearchResponse.builder()
				.responseInfo(resInfo)
				.property(propertyList)
				.build();
		return new ResponseEntity<>(response, HttpStatus.OK);
	}

	@PostMapping("/v1/_create")
	public ResponseEntity<PropertyResponse> create(@Valid @RequestBody PropertyRequest request) {
		List<RLProperty> properties = propertyService.createProperties(request);
		ResponseInfo resInfo = responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true);
		return new ResponseEntity<>(
				PropertyResponse.builder().responseInfo(resInfo).properties(properties).build(),
				HttpStatus.CREATED);
	}

	@PostMapping("/v1/_update")
	public ResponseEntity<PropertyResponse> update(@Valid @RequestBody PropertyRequest request) {
		List<RLProperty> properties = propertyService.updateProperties(request);
		ResponseInfo resInfo = responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true);
		return new ResponseEntity<>(
				PropertyResponse.builder().responseInfo(resInfo).properties(properties).build(),
				HttpStatus.OK);
	}

	@PostMapping("/v1/_search")
	public ResponseEntity<PropertyResponse> search(
			@RequestBody(required = false) PropertySearchRequest searchRequest,
			@Valid @ModelAttribute PropertySearchCriteria queryCriteria) {
		RequestInfo requestInfo = searchRequest != null ? searchRequest.getRequestInfo() : null;
		PropertySearchCriteria effectiveCriteria = mergeCriteria(
				searchRequest != null ? searchRequest.getSearchCriteria() : null,
				queryCriteria);
		List<RLProperty> properties = propertyService.searchProperties(effectiveCriteria);
		ResponseInfo resInfo = responseInfoFactory.createResponseInfoFromRequestInfo(requestInfo, true);
		return new ResponseEntity<>(
				PropertyResponse.builder().responseInfo(resInfo).properties(properties).build(),
				HttpStatus.OK);
	}

	private PropertySearchCriteria mergeCriteria(PropertySearchCriteria body, PropertySearchCriteria query) {
		if (body == null) {
			return query != null ? query : new PropertySearchCriteria();
		}
		if (query == null) {
			return body;
		}
		return PropertySearchCriteria.builder()
				.tenantId(StringUtils.hasText(query.getTenantId()) ? query.getTenantId() : body.getTenantId())
				.propertyIds(!CollectionUtils.isEmpty(query.getPropertyIds()) ? query.getPropertyIds() : body.getPropertyIds())
				.propertyId(StringUtils.hasText(query.getPropertyId()) ? query.getPropertyId() : body.getPropertyId())
				.areaCodes(!CollectionUtils.isEmpty(query.getAreaCodes()) ? query.getAreaCodes() : body.getAreaCodes())
				.areaCode(StringUtils.hasText(query.getAreaCode()) ? query.getAreaCode() : body.getAreaCode())
				.allotmentType(StringUtils.hasText(query.getAllotmentType()) ? query.getAllotmentType() : body.getAllotmentType())
				.propertyName(StringUtils.hasText(query.getPropertyName()) ? query.getPropertyName() : body.getPropertyName())
				.isActive(query.getIsActive() != null ? query.getIsActive() : body.getIsActive())
				.limit(query.getLimit() != null ? query.getLimit() : body.getLimit())
				.offset(query.getOffset() != null ? query.getOffset() : body.getOffset())
				.build();
	}

}
