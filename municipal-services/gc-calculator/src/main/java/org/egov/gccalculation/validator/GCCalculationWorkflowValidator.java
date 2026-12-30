package org.egov.gccalculation.validator;

import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.egov.gccalculation.constants.MRConstants;
import org.egov.gccalculation.util.CalculatorUtil;
import org.egov.gccalculation.web.models.Property;
import org.egov.gccalculation.web.models.Status;
import org.egov.gccalculation.web.models.GarbageConnection;
import org.egov.gccalculation.web.models.workflow.ProcessInstance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.*;

@Component
@Slf4j
public class GCCalculationWorkflowValidator {

	@Autowired
	private CalculatorUtil util;

	@Autowired
	private MDMSValidator mdmsValidator;

	 public Boolean applicationValidation(RequestInfo requestInfo,String tenantId,String connectionNo, Boolean genratedemand){
	    Map<String,String> errorMap = new HashMap<>();
		 List<GarbageConnection> waterConnectionList = util.getWaterConnection(requestInfo,connectionNo,tenantId);
		 GarbageConnection waterConnection = null;
		 if(!CollectionUtils.isEmpty(waterConnectionList)){
			 int size = waterConnectionList.size();
			 waterConnection = waterConnectionList.get(size-1);

			 String waterApplicationNumber = waterConnection.getApplicationNo();
			 waterConnectionValidation(requestInfo, tenantId, waterApplicationNumber, errorMap);

			 String propertyId = waterConnection.getPropertyId();
			 Property property = util.getProperty(requestInfo,tenantId,propertyId);
			 if (property != null) {
				 propertyValidation(requestInfo,tenantId,property,errorMap);
			 } else {
				 errorMap.put("PROPERTY_ERROR", "Property object is null");
			 }
		 }
		 else{
			 errorMap.put("GARBAGE_CONNECTION_ERROR",
					 "Garbage connection object is null");
		 }

        if(!CollectionUtils.isEmpty(errorMap))
			throw new CustomException(errorMap);

        return genratedemand;
	}

	public void waterConnectionValidation(RequestInfo requestInfo, String tenantId, String waterApplicationNumber,
			Map<String, String> errorMap) {
		Boolean isAddingMeterReadingAllowed = workflowValidation(requestInfo, tenantId, waterApplicationNumber);
		if (!isAddingMeterReadingAllowed)
			errorMap.put("WATER_APPLICATION_ERROR",
					"Demand cannot be generated as garbage connection application with application number "
							+ waterApplicationNumber + " is in workflow and not approved yet");
	}

	public void propertyValidation(RequestInfo requestInfo, String tenantId, Property property,
			Map<String, String> errorMap) {
		Boolean isApplicationApproved = propertyWorkflowValidation(requestInfo, tenantId, property.getAcknowldgementNumber());
		JSONObject mdmsResponse = getWnsPTworkflowConfig(requestInfo, tenantId);
		log.info("Property details {}", property.getStatus());
		if (mdmsResponse.optBoolean("inWorkflowStatusAllowed", false) && !isApplicationApproved) {
			if (property.getStatus() != null && property.getStatus().equals(Status.INWORKFLOW))
				isApplicationApproved = true;
		}

		if (property.getStatus() != null && property.getStatus().equals(Status.PENDINGWS))
			isApplicationApproved = true;

		if (!isApplicationApproved)
			errorMap.put("PROPERTY_APPLICATION_ERROR",
					"Demand cannot be generated as property application with application number "
							+ property.getAcknowldgementNumber() + " is not approved yet");
	}

	public Boolean workflowValidation(RequestInfo requestInfo, String tenantId, String businessIds) {
		List<ProcessInstance> processInstancesList = util.getWorkFlowProcessInstance(requestInfo, tenantId, businessIds);
		Boolean isAddingMeterReadingAllowed = false;
		if (CollectionUtils.isEmpty(processInstancesList)) {
			return isAddingMeterReadingAllowed;
		}
		for (ProcessInstance processInstances : processInstancesList) {
			if (processInstances != null && processInstances.getState() != null
					&& Boolean.TRUE.equals(processInstances.getState().getIsTerminateState())) {
				isAddingMeterReadingAllowed = true;
			}
		}

		return isAddingMeterReadingAllowed;
	}

	public Boolean propertyWorkflowValidation(RequestInfo requestInfo, String tenantId, String businessIds) {
		List<ProcessInstance> processInstancesList = util.getWorkFlowProcessInstance(requestInfo, tenantId, businessIds);
		Boolean isApplicationApproved = false;
		if (CollectionUtils.isEmpty(processInstancesList)) {
			return isApplicationApproved;
		}
		for (ProcessInstance processInstances : processInstancesList) {
			if (processInstances != null && processInstances.getState() != null
					&& Boolean.TRUE.equals(processInstances.getState().getIsTerminateState())) {
				isApplicationApproved = true;
			}
		}

		return isApplicationApproved;
	}

	public JSONObject getWnsPTworkflowConfig(RequestInfo requestInfo, String tenantId) {
		String stateTenant = (tenantId != null && tenantId.contains(".")) ? tenantId.split("\\.")[0] : tenantId;
		List<String> propertyModuleMasters = new ArrayList<>(Arrays.asList("PTWorkflow"));
		Map<String, List<String>> codes = mdmsValidator.getAttributeValues(stateTenant, MRConstants.PROPERTY_MASTER_MODULE,
				propertyModuleMasters, "$.*", MRConstants.PROPERTY_JSONPATH_ROOT, requestInfo);
		JSONObject response = new JSONObject();
		if (codes == null) {
			return response;
		}
		JSONObject obj = new JSONObject(codes);
		JSONArray configArray = obj.optJSONArray("PTWorkflow");
		if (configArray != null) {
			for (int i = 0; i < configArray.length(); i++) {
				JSONObject cfg = configArray.optJSONObject(i);
				if (cfg != null && cfg.optBoolean("enable", false)) {
					response = cfg;
				}
			}
		}
		return response;
	}
}
