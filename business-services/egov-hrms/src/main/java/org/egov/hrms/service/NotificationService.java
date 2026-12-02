package org.egov.hrms.service;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.hrms.model.Employee;
import org.egov.hrms.model.SMSRequest;
import org.egov.hrms.producer.HRMSProducer;
import org.egov.hrms.repository.RestCallRepository;
import org.egov.hrms.utils.HRMSConstants;
import org.egov.hrms.web.contract.EmployeeRequest;
import org.egov.hrms.web.contract.RequestInfoWrapper;
import org.egov.mdms.model.MdmsResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import com.jayway.jsonpath.JsonPath;

import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestTemplate;

@Service
@Slf4j
public class NotificationService {
	
	@Autowired
	private HRMSProducer producer;
	
	@Autowired
	private RestCallRepository repository;

	@Autowired
	private RestTemplate restTemplate;

	@Autowired
	private MDMSService mdmsService;

	@Value("${kafka.topics.notification.sms}")
    private String smsTopic;
    
    @Value("${egov.hrms.employee.app.link}")
    private String appLink;
    
	@Value("${egov.localization.host}")
	private String localizationHost;

	@Value("${egov.localization.search.endpoint}")
	private String localizationSearchEndpoint;

	@Value("${egov.otp.host}")
	private String otpHost;

	@Value("${egov.otp.create.endpoint}")
	private String otpCreateEndpoint;

	@Value("${egov.environment.domain}")
	private String envHost;



	/**
	 * Sends notification by putting the sms content onto the core-sms topic
	 * 
	 * @param request
	 * @param pwdMap
	 */
	public void sendNotification(EmployeeRequest request, Map<String, String> pwdMap) {
		if (request == null || CollectionUtils.isEmpty(request.getEmployees())) {
			return;
		}
		String messageTemplate = getMessage(request, HRMSConstants.HRMS_EMP_CREATE_LOCLZN_CODE);
		if (StringUtils.isEmpty(messageTemplate)) {
			return;
		}
		Map<String, String> tenantCityMap = Collections.emptyMap();
		if (messageTemplate.contains("$city") || messageTemplate.contains("$tenant")) {
			String rootTenantId = extractRootTenantId(request.getEmployees().get(0).getTenantId());
			tenantCityMap = fetchTenantCityNames(request.getRequestInfo(), rootTenantId);
		}
		for (Employee employee : request.getEmployees()) {
			if (employee == null || employee.getUser() == null
					|| StringUtils.isBlank(employee.getUser().getMobileNumber())) {
				continue;
			}
			try {
				String smsMessage = buildMessage(employee, messageTemplate, pwdMap, tenantCityMap);
				SMSRequest smsRequest = SMSRequest.builder()
						.mobileNumber(employee.getUser().getMobileNumber().trim())
						.message(smsMessage)
						.build();
				producer.push(smsTopic, smsRequest.getMobileNumber(), smsRequest);
			} catch (Exception e) {
				log.error("Failed to send employee creation SMS notification for employee {}: ",
						employee.getCode(), e);
			}
		}
	}

	public void sendReactivationNotification(EmployeeRequest request){
		String message = getMessage(request,HRMSConstants.HRMS_EMP_REACTIVATE_LOCLZN_CODE);
		if(StringUtils.isEmpty(message)) {
			log.info("SMS content has not been configured for this case");
			return;
		}
		RequestInfo requestInfo = request.getRequestInfo();
		for(Employee employee: request.getEmployees()) {
			if(employee.getReactivationDetails()!=null && employee.getReActivateEmployee()){
				String OTP = getOTP(employee,requestInfo);
				String link = envHost + "employee/user/otp";

				message = message.replace("{Employee Name}",employee.getUser().getName()).replace("{Username}",employee.getCode());
				message = message.replace("{date}",(employee.getReactivationDetails().get(0).getEffectiveFrom()).toString());
				message = message.replace("{password}",OTP).replace("{link}",link);

				SMSRequest smsRequest = SMSRequest.builder().mobileNumber(employee.getUser().getMobileNumber()).message(message).build();
				log.info(message );
				producer.push(smsTopic,smsRequest.getMobileNumber(), smsRequest);
			}

		}

	}

	public String getOTP(Employee employee,RequestInfo requestInfo){
		Map<String, Object> OTPRequest= new HashMap<>();
		Map<String, Object> otp= new HashMap<>();
		otp.put("mobileNumber",employee.getUser().getMobileNumber());
		otp.put("type","passwordreset");
		otp.put("tenantId",employee.getTenantId());
		otp.put("userType","EMPLOYEE");
		otp.put("identity",employee.getUser().getMobileNumber());

		OTPRequest.put("RequestInfo",requestInfo);
		OTPRequest.put("otp",otp);

		Object response = null;
		StringBuilder url = new StringBuilder();
		url.append(otpHost).append(otpCreateEndpoint);
		try {
			response = restTemplate.postForObject(url.toString(), OTPRequest, Map.class);
		}catch(Exception e) {
			log.error("Exception while creating user: ", e);
			return null;
		}
		String result = JsonPath.read(response, "$.otp.otp");
		return result;
	}
	
	/**
	 * Gets the message from localization
	 * 
	 * @param request
	 * @return
	 */
	public String getMessage(EmployeeRequest request, String msgCode) {
		if (request == null || CollectionUtils.isEmpty(request.getEmployees())
				|| StringUtils.isBlank(request.getEmployees().get(0).getTenantId())) {
			return null;
		}
		String tenantId = extractRootTenantId(request.getEmployees().get(0).getTenantId());
		Map<String, Map<String, String>> localizedMessageMap = getLocalisedMessages(request.getRequestInfo(), tenantId,
				HRMSConstants.HRMS_LOCALIZATION_ENG_LOCALE_CODE, HRMSConstants.HRMS_LOCALIZATION_MODULE_CODE);
		Map<String, String> messages = localizedMessageMap
				.get(HRMSConstants.HRMS_LOCALIZATION_ENG_LOCALE_CODE + "|" + tenantId);
		return messages != null ? messages.get(msgCode) : null;
	}

	/**
	 * Builds msg based on the format
	 * 
	 * @param employee
	 * @param message
	 * @param pwdMap
	 * @return
	 */
	public String buildMessage(Employee employee, String message, Map<String, String> pwdMap) {
		return buildMessage(employee, message, pwdMap, Collections.emptyMap());
	}

	/**
	 * Builds msg based on the format using resolved MDMS tenant city names.
	 *
	 * @param employee
	 * @param message
	 * @param pwdMap
	 * @param tenantCityMap
	 * @return
	 */
	public String buildMessage(Employee employee, String message, Map<String, String> pwdMap,
			Map<String, String> tenantCityMap) {
		if (StringUtils.isEmpty(message) || employee == null) {
			return message;
		}
		String userName = StringUtils.defaultString(employee.getCode());
		String password = (pwdMap != null) ? StringUtils.defaultString(pwdMap.get(employee.getUuid())) : "";
		String employeeName = (employee.getUser() != null)
				? StringUtils.defaultString(employee.getUser().getName()) : "";
		String cityName = resolveCityName(employee.getTenantId(), tenantCityMap);
		String link = StringUtils.defaultString(appLink);

		return message
				.replace("$username", userName)
				.replace("$password", password)
				.replace("$employeename", employeeName)
				.replace("$city", cityName)
				.replace("$tenant", cityName)
				.replace("$applink", link);
	}

	/**
	 * Fetches a map of tenant code (e.g. "pb.amritsar") to display city name (e.g. "Amritsar") from MDMS.
	 */
	@SuppressWarnings("unchecked")
	Map<String, String> fetchTenantCityNames(RequestInfo requestInfo, String rootTenantId) {
		Map<String, String> cityMap = new HashMap<>();
		if (mdmsService == null || StringUtils.isBlank(rootTenantId)) {
			return cityMap;
		}
		try {
			MdmsResponse mdmsResponse = mdmsService.fetchMDMSDataTenant(
					requestInfo != null ? requestInfo : new RequestInfo(), rootTenantId);
			if (mdmsResponse == null || mdmsResponse.getMdmsRes() == null) {
				return cityMap;
			}
			Object tenantModule = mdmsResponse.getMdmsRes().get("tenant");
			if (!(tenantModule instanceof Map)) {
				return cityMap;
			}
			Object tenantsObj = ((Map<String, Object>) tenantModule).get("tenants");
			if (!(tenantsObj instanceof List)) {
				return cityMap;
			}
			for (Object item : (List<?>) tenantsObj) {
				if (!(item instanceof Map)) {
					continue;
				}
				Map<String, Object> tenantEntry = (Map<String, Object>) item;
				Object codeObj = tenantEntry.get("code");
				if (codeObj == null) {
					continue;
				}
				String code = String.valueOf(codeObj).trim();
				String displayName = extractTenantDisplayName(tenantEntry);
				if (StringUtils.isNotBlank(code) && StringUtils.isNotBlank(displayName)) {
					cityMap.put(code, displayName);
				}
			}
		} catch (Exception e) {
			log.debug("Unable to fetch tenant city names from MDMS for tenant {}: {}", rootTenantId, e.getMessage());
		}
		return cityMap;
	}

	@SuppressWarnings("unchecked")
	private String extractTenantDisplayName(Map<String, Object> tenantEntry) {
		Object cityObj = tenantEntry.get("city");
		if (cityObj instanceof Map) {
			Object cityNameObj = ((Map<String, Object>) cityObj).get("name");
			if (cityNameObj != null && StringUtils.isNotBlank(String.valueOf(cityNameObj))) {
				return String.valueOf(cityNameObj).trim();
			}
		}
		Object nameObj = tenantEntry.get("name");
		return (nameObj != null) ? String.valueOf(nameObj).trim() : null;
	}

	private String resolveCityName(String tenantId, Map<String, String> tenantCityMap) {
		if (StringUtils.isBlank(tenantId)) {
			return "";
		}
		String trimmed = tenantId.trim();
		if (tenantCityMap != null && !tenantCityMap.isEmpty()) {
			String mapped = tenantCityMap.get(trimmed);
			if (StringUtils.isNotBlank(mapped)) {
				return mapped;
			}
			for (Map.Entry<String, String> entry : tenantCityMap.entrySet()) {
				if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(trimmed)
						&& StringUtils.isNotBlank(entry.getValue())) {
					return entry.getValue();
				}
			}
		}
		return formatTenantName(trimmed);
	}

	private String formatTenantName(String tenantId) {
		String[] tenantParts = tenantId.split("\\.");
		String clean = (tenantParts.length > 1) ? tenantParts[tenantParts.length - 1] : tenantId;
		String[] words = clean.trim().split("[_\\-\\s]+");
		StringBuilder sb = new StringBuilder();
		for (String word : words) {
			if (!word.isEmpty()) {
				if (sb.length() > 0) {
					sb.append(" ");
				}
				sb.append(Character.toUpperCase(word.charAt(0)))
						.append(word.substring(1).toLowerCase());
			}
		}
		return sb.toString();
	}

	private String extractRootTenantId(String tenantId) {
		if (StringUtils.isBlank(tenantId)) {
			return "";
		}
		String[] parts = tenantId.trim().split("\\.");
		return parts.length > 0 ? parts[0] : tenantId.trim();
	}
	
	/**
	 * Creates a cache for localization that gets refreshed at every call.
	 * 
	 * @param requestInfo
	 * @param tenantId
	 * @param locale
	 * @param module
	 * @return
	 */
	public Map<String, Map<String, String>> getLocalisedMessages(RequestInfo requestInfo, String tenantId, String locale, String module) {
		Map<String, Map<String, String>> localizedMessageMap = new HashMap<>();
		Map<String, String> mapOfCodesAndMessages = new HashMap<>();
		StringBuilder uri = new StringBuilder();
		RequestInfoWrapper requestInfoWrapper = new RequestInfoWrapper();
		requestInfoWrapper.setRequestInfo(requestInfo);
		tenantId = extractRootTenantId(tenantId);
		uri.append(localizationHost).append(localizationSearchEndpoint).append("?tenantId=" + tenantId)
				.append("&module=" + module).append("&locale=" + locale);
		List<String> codes = null;
		List<String> messages = null;
		Object result = null;
		try {
			result = repository.fetchResult(uri, requestInfoWrapper);
			codes = JsonPath.read(result, HRMSConstants.HRMS_LOCALIZATION_CODES_JSONPATH);
			messages = JsonPath.read(result, HRMSConstants.HRMS_LOCALIZATION_MSGS_JSONPATH);
		} catch (Exception e) {
			log.error("Exception while fetching from localization: " + e);
		}
		if (null != result && codes != null && messages != null) {
			int count = Math.min(codes.size(), messages.size());
			for (int i = 0; i < count; i++) {
				mapOfCodesAndMessages.put(codes.get(i), messages.get(i));
			}
			localizedMessageMap.put(locale + "|" + tenantId, mapOfCodesAndMessages);
		}
		
		return localizedMessageMap;
	}

}
