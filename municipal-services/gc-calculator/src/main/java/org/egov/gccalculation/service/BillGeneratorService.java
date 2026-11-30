package org.egov.gccalculation.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.egov.gccalculation.repository.BillGeneratorDao;
import org.egov.gccalculation.repository.GCCalculationDao;
import org.egov.gccalculation.validator.BillGenerationValidator;
import org.egov.gccalculation.web.models.AuditDetails;
import org.egov.gccalculation.web.models.BillGenerationReq;
import org.egov.gccalculation.web.models.BillGenerationSearchCriteria;
import org.egov.gccalculation.web.models.BillScheduler;
import org.egov.gccalculation.web.models.BillStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;

import org.egov.gccalculation.constants.GCCalculationConstant;


@Service
@Slf4j
public class BillGeneratorService {

	@Autowired
	private EnrichmentService enrichmentService;

	@Autowired
	private BillGeneratorDao billGeneratorDao;
	
	@Autowired
	private GCCalculationDao waterCalculatorDao;
	
	@Autowired
	private BillGenerationValidator billGenerationValidator;

	public List<BillScheduler> saveBillGenerationDetails(BillGenerationReq billRequest) {
		List<BillScheduler> billSchedulers = new ArrayList<>();
		String uuid = billRequest.getRequestInfo() != null && billRequest.getRequestInfo().getUserInfo() != null
				? billRequest.getRequestInfo().getUserInfo().getUuid()
				: null;
		AuditDetails auditDetails = enrichmentService.getAuditDetails(uuid, true);

		billRequest.getBillScheduler().setId(UUID.randomUUID().toString());
		billRequest.getBillScheduler().setAuditDetails(auditDetails);
		billRequest.getBillScheduler().setStatus(BillStatus.INITIATED);
		billRequest.getBillScheduler().setTransactionType(GCCalculationConstant.GC_BILL_SCHEDULER_TRANSACTION);

		billGeneratorDao.saveBillGenertaionDetails(billRequest);
		billSchedulers.add(billRequest.getBillScheduler());
		return billSchedulers;
	}

	public List<BillScheduler> getBillGenerationDetails(BillGenerationSearchCriteria criteria) {

		return billGeneratorDao.getBillGenerationDetails(criteria);
	}

	public List<BillScheduler> getBillGenerationGroup(BillGenerationSearchCriteria criteria) {

		return billGeneratorDao.getBillGenerationGroup(criteria);
	}

	public List<BillScheduler> bulkbillgeneration(BillGenerationReq billGenerationReq) {
		List<BillScheduler> billDetails = new ArrayList<>();
		if (billGenerationReq == null || billGenerationReq.getBillScheduler() == null) {
			return billDetails;
		}
		BillScheduler sourceScheduler = billGenerationReq.getBillScheduler();

		if (Boolean.TRUE.equals(sourceScheduler.getIsBatch())) {
			List<String> listOfLocalities = waterCalculatorDao.getLocalityList(sourceScheduler.getTenantId(),
					sourceScheduler.getLocality());
			if (listOfLocalities != null) {
				for (String localityName : listOfLocalities) {
					BillGenerationReq iterReq = createIterationRequest(billGenerationReq.getRequestInfo(),
							sourceScheduler, localityName, sourceScheduler.getGroup(), sourceScheduler.getGrup());
					boolean localityStatus = billGenerationValidator.checkBillingCycleDates(iterReq,
							iterReq.getRequestInfo());
					if (!localityStatus) {
						billDetails.addAll(saveBillGenerationDetails(iterReq));
					}
				}
			}
		} else if (sourceScheduler.getGroup() != null && !sourceScheduler.getGroup().isEmpty()) {
			List<String> temp = new ArrayList<>(sourceScheduler.getGroup());
			for (String grup : temp) {
				BillGenerationReq iterReq = createIterationRequest(billGenerationReq.getRequestInfo(),
						sourceScheduler, sourceScheduler.getLocality(), null, grup);
				boolean check = billGenerationValidator.checkBillingCycleDates(iterReq, iterReq.getRequestInfo());
				if (!check) {
					billDetails.addAll(saveBillGenerationDetails(iterReq));
				} else {
					log.info("Bills Are Already In Initiated Or InProgress For Group--> {}", grup);
				}
			}
		} else {
			BillGenerationReq iterReq = createIterationRequest(billGenerationReq.getRequestInfo(),
					sourceScheduler, sourceScheduler.getLocality(), sourceScheduler.getGroup(),
					sourceScheduler.getGrup());
			billGenerationValidator.validateBillingCycleDates(iterReq, iterReq.getRequestInfo());
			billDetails.addAll(saveBillGenerationDetails(iterReq));
		}

		return billDetails;
	}

	private BillGenerationReq createIterationRequest(org.egov.common.contract.request.RequestInfo requestInfo,
			BillScheduler source, String locality, List<String> group, String grup) {
		BillScheduler copy = BillScheduler.builder()
				.id(source.getId())
				.transactionType(source.getTransactionType())
				.locality(locality)
				.billingcycleStartdate(source.getBillingcycleStartdate())
				.billingcycleEnddate(source.getBillingcycleEnddate())
				.status(source.getStatus())
				.isBatch(source.getIsBatch())
				.auditDetails(source.getAuditDetails())
				.tenantId(source.getTenantId())
				.group(group)
				.grup(grup)
				.build();
		return BillGenerationReq.builder().requestInfo(requestInfo).billScheduler(copy).build();
	}
		
	
	
	
	
	
}
