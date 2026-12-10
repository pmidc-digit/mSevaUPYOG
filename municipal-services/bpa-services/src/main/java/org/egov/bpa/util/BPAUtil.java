package org.egov.bpa.util;

import static org.egov.bpa.util.BPAConstants.BILL_AMOUNT;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.egov.bpa.config.BPAConfiguration;
import org.egov.bpa.repository.ServiceRequestRepository;
import org.egov.bpa.web.model.AuditDetails;
import org.egov.bpa.web.model.BPA;
import org.egov.bpa.web.model.BPARequest;
import org.egov.bpa.web.model.RequestInfoWrapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.mdms.model.MasterDetail;
import org.egov.mdms.model.MdmsCriteria;
import org.egov.mdms.model.MdmsCriteriaReq;
import org.egov.mdms.model.ModuleDetail;
import org.egov.tracer.model.CustomException;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.Option;
import com.jayway.jsonpath.spi.json.JacksonJsonProvider;
import com.jayway.jsonpath.spi.json.JsonProvider;
import com.jayway.jsonpath.spi.mapper.JacksonMappingProvider;
import com.jayway.jsonpath.spi.mapper.MappingProvider;

@Component
public class BPAUtil {

	private BPAConfiguration config;

	@Autowired
	private ServiceRequestRepository serviceRequestRepository;

	@Autowired
	public BPAUtil(BPAConfiguration config, ServiceRequestRepository serviceRequestRepository) {
		this.config = config;
		this.serviceRequestRepository = serviceRequestRepository;
	}

	/**
	 * Method to return auditDetails for create/update flows
	 *
	 * @param by
	 * @param isCreate
	 * @return AuditDetails
	 */
	public AuditDetails getAuditDetails(String by, Boolean isCreate) {
		Long time = System.currentTimeMillis();
		if (isCreate)
			return AuditDetails.builder().createdBy(by).lastModifiedBy(by).createdTime(time).lastModifiedTime(time)
					.build();
		else
			return AuditDetails.builder().lastModifiedBy(by).lastModifiedTime(time).build();
	}

	/**
	 * Returns the URL for MDMS search end point
	 *
	 * @return URL for MDMS search end point
	 */
	public StringBuilder getMdmsSearchUrl() {
		return new StringBuilder().append(config.getMdmsHost()).append(config.getMdmsEndPoint());
	}

	/**
	 * Creates request to search ApplicationType and etc from MDMS
	 * 
	 * @param requestInfo
	 *            The requestInfo of the request
	 * @param tenantId
	 *            The tenantId of the BPA
	 * @return request to search ApplicationType and etc from MDMS
	 */
	public List<ModuleDetail> getBPAModuleRequest() {

		// master details for BPA module
		List<MasterDetail> bpaMasterDtls = new ArrayList<>();

		// filter to only get code field from master data
		final String filterCode = "$.[?(@.active==true)].code";

		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.APPLICATION_TYPE).filter(filterCode).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.SERVICE_TYPE).filter(filterCode).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.DOCUMENT_TYPE_MAPPING).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.RISKTYPE_COMPUTATION).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.OCCUPANCY_TYPE).filter(filterCode).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.SUB_OCCUPANCY_TYPE).filter(filterCode).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.USAGES).filter(filterCode).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.CalculationType).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.CHECKLIST_NAME).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.NOC_TYPE_MAPPING).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.BUILDING_HEIGHT).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.WORKFLOW_CONFIG).build());
		bpaMasterDtls.add(MasterDetail.builder().name(BPAConstants.PROPERTY_USAGE).build());
		ModuleDetail bpaModuleDtls = ModuleDetail.builder().masterDetails(bpaMasterDtls)
				.moduleName(BPAConstants.BPA_MODULE).build();

		// master details for common-masters module
		List<MasterDetail> commonMasterDetails = new ArrayList<>();
		commonMasterDetails
				.add(MasterDetail.builder().name(BPAConstants.OWNERSHIP_CATEGORY).filter(filterCode).build());
		commonMasterDetails.add(MasterDetail.builder().name(BPAConstants.OWNER_TYPE).filter(filterCode).build());
		commonMasterDetails.add(MasterDetail.builder().name(BPAConstants.DOCUMENT_TYPE).filter(filterCode).build());
		ModuleDetail commonMasterMDtl = ModuleDetail.builder().masterDetails(commonMasterDetails)
				.moduleName(BPAConstants.COMMON_MASTERS_MODULE).build();
		
		// master details for NOC module
		List<MasterDetail> nocMasterDetails = new ArrayList<>();
		nocMasterDetails
				.add(MasterDetail.builder().name(BPAConstants.NOC_TYPE).build());
		ModuleDetail nocMDtl = ModuleDetail.builder().masterDetails(nocMasterDetails)
				.moduleName(BPAConstants.NOC_MODULE).build();
		
		//Tenant module for Ulb type 
		List<MasterDetail> tenantMasterDetails = new ArrayList<>();
		tenantMasterDetails
				.add(MasterDetail.builder().name(BPAConstants.TENANTS).build());
		ModuleDetail tenantMDtl = ModuleDetail.builder().masterDetails(tenantMasterDetails)
				.moduleName(BPAConstants.TENANT_MODULE).build();

		return Arrays.asList(bpaModuleDtls, commonMasterMDtl, nocMDtl, tenantMDtl);

	}

	/**
	 * prepares the mdms request object
	 * @param requestInfo
	 * @param tenantId
	 * @return
	 */
	public MdmsCriteriaReq getMDMSRequest(RequestInfo requestInfo, String tenantId) {
		List<ModuleDetail> moduleRequest = getBPAModuleRequest();

		List<ModuleDetail> moduleDetails = new LinkedList<>();
		moduleDetails.addAll(moduleRequest);

		MdmsCriteria mdmsCriteria = MdmsCriteria.builder().moduleDetails(moduleDetails).tenantId(tenantId).build();

		MdmsCriteriaReq mdmsCriteriaReq = MdmsCriteriaReq.builder().mdmsCriteria(mdmsCriteria).requestInfo(requestInfo)
				.build();
		return mdmsCriteriaReq;
	}

	/**
	 * makes mdms call with the given criteria and reutrn mdms data
	 * @param requestInfo
	 * @param tenantId
	 * @return
	 */
	public Object mDMSCall(RequestInfo requestInfo, String tenantId) {
		MdmsCriteriaReq mdmsCriteriaReq = getMDMSRequest(requestInfo, tenantId);
		Object result = serviceRequestRepository.fetchResult(getMdmsSearchUrl(), mdmsCriteriaReq);
		return result;
	}
	
	/**
	 * json path's defuault cofig to read/parse the json
	 */
	public void defaultJsonPathConfig() {
		Configuration.setDefaults(new Configuration.Defaults() {

			private final JsonProvider jsonProvider = new JacksonJsonProvider();
			private final MappingProvider mappingProvider = new JacksonMappingProvider();

			@Override
			public JsonProvider jsonProvider() {
				return jsonProvider;
			}

			@Override
			public MappingProvider mappingProvider() {
				return mappingProvider;
			}

			@Override
			public Set<Option> options() {
				return EnumSet.noneOf(Option.class);
			}
		});
	}

	/**
	 * fetch the busniess servce of the current record
	 * @param applicationType
	 * @param serviceType
	 * @return
	 */
	public ArrayList<String> getBusinessService(String applicationType, String serviceType) {
		Map<String, Map<String, String>> appSrvTypeBussSrvCode = config.getAppSrvTypeBussSrvCode();
		String[] codes = null;
		Map<String, String> serviceTypeMap = appSrvTypeBussSrvCode.get(applicationType);
		if (!CollectionUtils.isEmpty(serviceTypeMap)) {
			if (serviceType != null) {
				String serviceCodes = serviceTypeMap.get(serviceType);
				codes = serviceCodes.split(",");
			} else {
				codes = (String[]) serviceTypeMap.values().toArray(new String[serviceTypeMap.size()]);
				codes = codes[0].toString().split(",");
			}
		}else{
			codes = new String[0];
		}
		return  new ArrayList<String>(Arrays.asList(codes));
	}

	/**
	 * Fetch the demand amount of the BPA
	 * @param bpaRequest
	 * @return
	 */
	public BigDecimal getDemandAmount(BPARequest bpaRequest) {
		BPA bpa = bpaRequest.getBPA();
		RequestInfo requestInfo = bpaRequest.getRequestInfo();
		LinkedHashMap responseMap = (LinkedHashMap) serviceRequestRepository.fetchResult(getBillUri(bpa),
				new RequestInfoWrapper(requestInfo));
		JSONObject jsonObject = new JSONObject(responseMap);
		double amount = 0.0;
		try {
			JSONArray demandArray = (JSONArray) jsonObject.get("Demands");
			if (demandArray != null && demandArray.length() > 0) {
				JSONObject firstElement = (JSONObject) demandArray.get(0);
				if (firstElement != null) {
					JSONArray demandDetails = (JSONArray) firstElement.get("demandDetails");
					if (demandDetails != null) {
						for (int i = 0; i < demandDetails.length(); i++) {
							JSONObject object = (JSONObject) demandDetails.get(i);
							Double taxAmt = Double.valueOf((object.get("taxAmount").toString()));
							amount = amount + taxAmt;
						}
					}
				}
			}
			return BigDecimal.valueOf(amount);
		} catch (Exception e) {
			throw new CustomException("PARSING ERROR", "Failed to parse the response using jsonPath: " + BILL_AMOUNT);
		}
	}

	/**
	 * gererate bill url with the query params
	 * @param bpa
	 * @return
	 */
	public StringBuilder getBillUri(BPA bpa) {
		String code = getFeeBusinessSrvCode(bpa);

		StringBuilder builder = new StringBuilder(config.getBillingHost());
		builder.append(config.getDemandSearchEndpoint());
		builder.append("?tenantId=");
		builder.append(bpa.getTenantId());
		builder.append("&consumerCode=");
		builder.append(bpa.getApplicationNo());
		builder.append("&businessService=");
		builder.append(code);
		return builder;
	}
	
	/**
	 * return the FeeBusiness Service code based on the BPA workflowCode, BPA Status
	 * @param bpa
	 * @return
	 */
	public String getFeeBusinessSrvCode(BPA bpa) {
		Map<String, Map<String, String>> wfStBSrvMap = config.getWorkflowStatusFeeBusinessSrvMap();
		String businessSrvCode = null;
		Map<String, String> statusBusSrvMap = wfStBSrvMap != null ? wfStBSrvMap.get(bpa.getBusinessService()) : null;
		if (!CollectionUtils.isEmpty(statusBusSrvMap) && bpa.getStatus() != null) {
			businessSrvCode = statusBusSrvMap.get(bpa.getStatus());
			if (businessSrvCode == null) {
				for (Map.Entry<String, String> entry : statusBusSrvMap.entrySet()) {
					if (StringUtils.endsWithIgnoreCase(bpa.getStatus(), entry.getKey())) {
						businessSrvCode = entry.getValue();
						break;
					}
				}
			}
		}
		return businessSrvCode;
		
	}
	
	/**
	 * Returns the URL for Process Instances search for Auto Escalation end point
	 *
	 * @return URL for MDMS search end point
	 */
	public StringBuilder getAutoEscalationApplicationsURL(Map<String, Object> autoEscalationMdmsData, Set<LocalDate> holidayList) {
		
		Long stateSla = Long.valueOf(autoEscalationMdmsData.get("stateSLA").toString());
		Long slaDays = stateSla / BPAConstants.DAY_TO_MILLISECOND;
		LocalDate slaStartWorkingDate = getPastNthWorkingDay(slaDays, holidayList);
		Long sla = ChronoUnit.DAYS.between(slaStartWorkingDate, LocalDate.now()) * BPAConstants.DAY_TO_MILLISECOND;
		
		StringBuilder uri = new StringBuilder(config.getWfHost());
		uri.append(config.getWfAutoEscalationPath());
		uri.append("?businessService=");
		uri.append(autoEscalationMdmsData.get("businessService"));
		uri.append("&moduleName=");
		uri.append(autoEscalationMdmsData.get("module"));
		uri.append("&sla=");
		uri.append(sla);
		uri.append("&startSlaState=");
		uri.append(autoEscalationMdmsData.get("startSlaState"));
		uri.append("&currentStates=");
		uri.append(autoEscalationMdmsData.get("state"));
		
		
		return uri;
	}
	
	/**
	 * prepares the mdms request object
	 * @param requestInfo
	 * @param tenantId
	 * @return
	 */
	public MdmsCriteriaReq getMDMSRequestForAutoEscalationData(RequestInfo requestInfo, String tenantId) {
		final String filterCode = "$.[?(@.active=='true' && @.module=='bpa-service' )]";
		
		String holidayListFilter = "";
		int month = LocalDate.now().getMonth().getValue();
		int year = LocalDate.now().getYear();
		
		if(month == 1)
			holidayListFilter = "$.[?(@.year == " + year + " || @.year == " + (year - 1) + ")]";
		else
			holidayListFilter = "$.[?(@.year == " + year + ")]";

		ModuleDetail bpaModuleDtls = ModuleDetail.builder()
				.masterDetails(Arrays.asList(MasterDetail.builder().name("AutoEscalation").filter(filterCode).build()))
				.moduleName("Workflow").build();
		ModuleDetail holidayListDtls = ModuleDetail.builder()
				.masterDetails(Arrays.asList(MasterDetail.builder().name("Holidays").filter(holidayListFilter).build()))
				.moduleName("common-masters").build();
		List<ModuleDetail> moduleRequest = Arrays.asList(bpaModuleDtls, holidayListDtls);

		List<ModuleDetail> moduleDetails = new LinkedList<>();
		moduleDetails.addAll(moduleRequest);

		MdmsCriteria mdmsCriteria = MdmsCriteria.builder().moduleDetails(moduleDetails).tenantId(tenantId).build();

		return MdmsCriteriaReq.builder().mdmsCriteria(mdmsCriteria).requestInfo(requestInfo)
				.build();
	}
	
	/**
	 * Find the past working day for the provided date
	 * 
	 * @param Number Of Days
	 * @param holidays
	 * @return
	 */
	public LocalDate getPastNthWorkingDay(long days, Set<LocalDate> holidays) {
		if (days < 0) throw new IllegalArgumentException("n must be >= 0");

		LocalDate date = LocalDate.now();

		// If starting on weekend, move to previous Friday
		DayOfWeek dow = date.getDayOfWeek();
		if (dow == DayOfWeek.SATURDAY) date = date.minusDays(1);
		else if (dow == DayOfWeek.SUNDAY) date = date.minusDays(2);

		long remaining = days;
		while (remaining > 0) {
			date = date.minusDays(1);
			DayOfWeek d = date.getDayOfWeek();

			boolean isWeekend = (d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY);
			boolean isHoliday = holidays.contains(date);

			if (!isWeekend && !isHoliday) {
				remaining--;
			}
		}
		return date;
	}

	public StringBuilder getAutoJumpConfigSearchURL() {
		StringBuilder uri = new StringBuilder(config.getWfHost());
		uri.append(config.getWfAutoJumpConfigPath());
		uri.append("?modules=");
		uri.append(BPAConstants.MODULENAME);
		uri.append("&isActive=");
		uri.append(true);
		return uri;
	}
	
}
