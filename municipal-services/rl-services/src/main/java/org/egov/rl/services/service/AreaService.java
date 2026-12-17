package org.egov.rl.services.service;

import java.util.List;
import java.util.UUID;

import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.services.config.RentLeaseConfiguration;
import org.egov.rl.services.models.AreaRequest;
import org.egov.rl.services.models.AreaSearchCriteria;
import org.egov.rl.services.models.AuditDetails;
import org.egov.rl.services.models.RLArea;
import org.egov.rl.services.producer.AllotmentProducer;
import org.egov.rl.services.repository.AreaRepository;
import org.egov.rl.services.util.RentLeaseUtil;
import org.egov.rl.services.validator.AreaValidator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class AreaService {

	@Autowired
	private AreaValidator areaValidator;

	@Autowired
	private AreaRepository areaRepository;

	@Autowired
	private AllotmentProducer allotmentProducer;

	@Autowired
	private RentLeaseConfiguration configs;

	@Autowired
	private RentLeaseUtil util;

	public List<RLArea> createAreas(AreaRequest request) {
		areaValidator.validateCreate(request);
		String actor = resolveActor(request.getRequestInfo());
		for (RLArea area : request.getAreas()) {
			if (area.getId() == null || area.getId().trim().isEmpty()) {
				area.setId(UUID.randomUUID().toString());
			}
			if (area.getIsActive() == null) {
				area.setIsActive(Boolean.TRUE);
			}
			AuditDetails audit = util.getAuditDetails(actor, true);
			area.setAuditDetails(audit);
		}
		allotmentProducer.push(configs.getSaveRLAreaTopic(), request);
		return request.getAreas();
	}

	public List<RLArea> updateAreas(AreaRequest request) {
		areaValidator.validateUpdate(request);
		String actor = resolveActor(request.getRequestInfo());
		for (RLArea area : request.getAreas()) {
			if (area.getIsActive() == null) {
				area.setIsActive(Boolean.TRUE);
			}
			AuditDetails audit = util.getAuditDetails(actor, false);
			area.setAuditDetails(audit);
		}
		allotmentProducer.push(configs.getUpdateRLAreaTopic(), request);
		return request.getAreas();
	}

	public List<RLArea> searchAreas(AreaSearchCriteria criteria) {
		return areaRepository.search(criteria);
	}

	private String resolveActor(RequestInfo requestInfo) {
		if (requestInfo != null && requestInfo.getUserInfo() != null && requestInfo.getUserInfo().getUuid() != null) {
			return requestInfo.getUserInfo().getUuid();
		}
		return "SYSTEM";
	}
}
