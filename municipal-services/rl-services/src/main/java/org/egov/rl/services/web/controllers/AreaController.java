package org.egov.rl.services.web.controllers;

import java.util.List;

import javax.validation.Valid;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.response.ResponseInfo;
import org.egov.rl.services.models.AreaRequest;
import org.egov.rl.services.models.AreaResponse;
import org.egov.rl.services.models.AreaSearchCriteria;
import org.egov.rl.services.models.AreaSearchRequest;
import org.egov.rl.services.models.RLArea;
import org.egov.rl.services.service.AreaService;
import org.egov.rl.services.util.ResponseInfoFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/area")
public class AreaController {

	@Autowired
	private AreaService areaService;

	@Autowired
	private ResponseInfoFactory responseInfoFactory;

	@PostMapping("/v1/_create")
	public ResponseEntity<AreaResponse> create(@Valid @RequestBody AreaRequest request) {
		List<RLArea> areas = areaService.createAreas(request);
		ResponseInfo resInfo = responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true);
		return new ResponseEntity<>(AreaResponse.builder().responseInfo(resInfo).areas(areas).build(), HttpStatus.CREATED);
	}

	@PostMapping("/v1/_update")
	public ResponseEntity<AreaResponse> update(@Valid @RequestBody AreaRequest request) {
		List<RLArea> areas = areaService.updateAreas(request);
		ResponseInfo resInfo = responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true);
		return new ResponseEntity<>(AreaResponse.builder().responseInfo(resInfo).areas(areas).build(), HttpStatus.OK);
	}

	@PostMapping("/v1/_search")
	public ResponseEntity<AreaResponse> search(
			@RequestBody(required = false) AreaSearchRequest searchRequest,
			@Valid @ModelAttribute AreaSearchCriteria queryCriteria) {
		RequestInfo requestInfo = searchRequest != null ? searchRequest.getRequestInfo() : null;
		AreaSearchCriteria effectiveCriteria = mergeCriteria(
				searchRequest != null ? searchRequest.getSearchCriteria() : null,
				queryCriteria);
		List<RLArea> areas = areaService.searchAreas(effectiveCriteria);
		ResponseInfo resInfo = responseInfoFactory.createResponseInfoFromRequestInfo(requestInfo, true);
		return new ResponseEntity<>(AreaResponse.builder().responseInfo(resInfo).areas(areas).build(), HttpStatus.OK);
	}

	private AreaSearchCriteria mergeCriteria(AreaSearchCriteria body, AreaSearchCriteria query) {
		if (body == null) {
			return query != null ? query : new AreaSearchCriteria();
		}
		if (query == null) {
			return body;
		}
		return AreaSearchCriteria.builder()
				.tenantId(StringUtils.hasText(query.getTenantId()) ? query.getTenantId() : body.getTenantId())
				.codes(!CollectionUtils.isEmpty(query.getCodes()) ? query.getCodes() : body.getCodes())
				.name(StringUtils.hasText(query.getName()) ? query.getName() : body.getName())
				.isActive(query.getIsActive() != null ? query.getIsActive() : body.getIsActive())
				.limit(query.getLimit() != null ? query.getLimit() : body.getLimit())
				.offset(query.getOffset() != null ? query.getOffset() : body.getOffset())
				.build();
	}
}
