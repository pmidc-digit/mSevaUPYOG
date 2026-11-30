package org.egov.gccalculation.validator;

import java.util.List;
import java.util.Map;

import org.egov.common.contract.request.RequestInfo;
import org.egov.gccalculation.constants.GCCalculationConstant;
import org.egov.tracer.model.CustomException;
import org.egov.gccalculation.repository.BillGeneratorDao;
import org.egov.gccalculation.util.CalculatorUtil;
import org.egov.gccalculation.web.models.BillGenerationReq;
import org.egov.gccalculation.web.models.BillScheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class BillGenerationValidator {

	@Autowired
	private CalculatorUtil calculatorUtils;

	@Autowired
	private BillGeneratorDao billGeneratorDao;

	public void validateBillingCycleDates(BillGenerationReq billGenerationReq, RequestInfo requestInfo) {
		populateBillingCycleDates(billGenerationReq, requestInfo);
		validateExistingScheduledBillStatus(billGenerationReq);
	}

	private void validateExistingScheduledBillStatus(BillGenerationReq billGenerationReq) {
		if (hasExistingScheduledBillStatus(billGenerationReq)) {
			throw new CustomException(GCCalculationConstant.WS_DUPLICATE_BILL_SCHEDULER,
					GCCalculationConstant.WS_DUPLICATE_BILL_SCHEDULER_MSG
							+ billGenerationReq.getBillScheduler().getLocality());
		}
	}

	public boolean checkBillingCycleDates(BillGenerationReq billGenerationReq, RequestInfo requestInfo) {
		populateBillingCycleDates(billGenerationReq, requestInfo);
		return hasExistingScheduledBillStatus(billGenerationReq);
	}

	private void populateBillingCycleDates(BillGenerationReq billGenerationReq, RequestInfo requestInfo) {
		String transactionType = billGenerationReq.getBillScheduler().getTransactionType();
		Map<String, Object> billingMasterData = calculatorUtils.loadBillingFrequencyMasterData(requestInfo,
				billGenerationReq.getBillScheduler().getTenantId(), transactionType);

		if (billingMasterData == null || billingMasterData.get("taxPeriodFrom") == null
				|| billingMasterData.get("taxPeriodTo") == null) {
			throw new CustomException(GCCalculationConstant.WS_NO_BILLING_PERIOD_MSG,
					GCCalculationConstant.WS_NO_BILLING_PERIOD_MSG);
		}
		long taxPeriodFrom = ((Number) billingMasterData.get("taxPeriodFrom")).longValue();
		long taxPeriodTo = ((Number) billingMasterData.get("taxPeriodTo")).longValue();

		billGenerationReq.getBillScheduler().setBillingcycleStartdate(taxPeriodFrom);
		billGenerationReq.getBillScheduler().setBillingcycleEnddate(taxPeriodTo);
	}

	private boolean hasExistingScheduledBillStatus(BillGenerationReq billGenerationReq) {
		BillScheduler billScheduler = billGenerationReq.getBillScheduler();
		List<String> status = billGeneratorDao.fetchExistingBillSchedularStatusForLocality(billScheduler.getLocality(),
				billScheduler.getBillingcycleStartdate(), billScheduler.getBillingcycleEnddate(),
				billScheduler.getTenantId(), billScheduler.getGrup());

		return status != null && (status.contains("INITIATED") || status.contains("INPROGRESS"));
	}

	

}
