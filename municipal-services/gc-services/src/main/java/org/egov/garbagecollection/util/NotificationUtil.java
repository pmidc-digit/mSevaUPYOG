package org.egov.garbagecollection.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.Filter;
import com.jayway.jsonpath.JsonPath;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.garbagecollection.config.GCConfiguration;
import org.egov.garbagecollection.constants.GCConstants;
import org.egov.garbagecollection.producer.GCProducer;
import org.egov.garbagecollection.repository.ServiceRequestRepository;
import org.egov.garbagecollection.service.UserService;
import org.egov.garbagecollection.web.models.*;
import org.egov.mdms.model.MasterDetail;
import org.egov.mdms.model.MdmsCriteria;
import org.egov.mdms.model.MdmsCriteriaReq;
import org.egov.mdms.model.ModuleDetail;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.web.client.RestTemplate;

import java.util.*;

import static com.jayway.jsonpath.Criteria.where;
import static com.jayway.jsonpath.Filter.filter;
import static org.egov.garbagecollection.constants.GCConstants.*;

@Component
@Slf4j
public class NotificationUtil {
	
	@Autowired
	private GCConfiguration config;
	
	@Autowired
	private ServiceRequestRepository serviceRequestRepository;
	
	@Autowired
	private GCProducer producer;

	@Autowired
	private RestTemplate restTemplate;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private UserService userService;
	/**
	 * Returns the uri for the localization call
	 * 
	 * @param tenantId
	 *            TenantId demand Notification Obj
	 * @return The uri for localization search call
	 */
	public StringBuilder getUri(String tenantId, RequestInfo requestInfo) {

		if (Boolean.TRUE.equals(config.getIsLocalizationStateLevel()) && tenantId != null && tenantId.contains("."))
			tenantId = tenantId.split("\\.")[0];

		String locale = GCConstants.NOTIFICATION_LOCALE;
		if (requestInfo != null && !StringUtils.isEmpty(requestInfo.getMsgId())) {
			String[] parts = requestInfo.getMsgId().split("\\|");
			if (parts.length >= 2 && !StringUtils.isEmpty(parts[1])) {
				locale = parts[1];
			}
		}
		StringBuilder uri = new StringBuilder();
		uri.append(config.getLocalizationHost()).append(config.getLocalizationContextPath())
				.append(config.getLocalizationSearchEndpoint()).append("?").append("locale=").append(locale)
				.append("&tenantId=").append(tenantId).append("&module=").append(MODULE);

		return uri;
	}
	
	/**
	 * Fetches messages from localization service
	 * 
	 * @param tenantId
	 *            tenantId of the connection
	 * @param requestInfo
	 *            The requestInfo of the request
	 * @return Localization messages for the module
	 */
	public String getLocalizationMessages(String tenantId, RequestInfo requestInfo) {
		@SuppressWarnings("rawtypes")
		LinkedHashMap responseMap = (LinkedHashMap) serviceRequestRepository.fetchResult(getUri(tenantId, requestInfo),
				requestInfo);
		return responseMap != null ? new JSONObject(responseMap).toString() : "{}";
	}
	
	/**
	 * Extracts message for the specific code
	 * 
	 * @param notificationCode The code for which message is required
	 * @param localizationMessage The localization messages
	 * @return message for the specific code, or null silently if absent
	 */
	@SuppressWarnings("unchecked")
	public String getMessageTemplate(String notificationCode, String localizationMessage) {
		if (StringUtils.isEmpty(notificationCode) || StringUtils.isEmpty(localizationMessage)) {
			return null;
		}
		String path = "$..messages[?(@.code==\"{}\")].message";
		path = path.replace("{}", notificationCode);
		try {
			List<String> messageObj = (List<String>) JsonPath.parse(localizationMessage).read(path);
			if (messageObj != null && !messageObj.isEmpty()) {
				return messageObj.get(0);
			}
		} catch (Exception e) {
			log.debug("Localization template lookup returned no message for code {}", notificationCode);
		}
		return null;
	}

	public boolean hasValidEmail(String email) {
		return email != null && !email.trim().isEmpty() && email.contains("@");
	}

	public boolean hasValidMobileNumber(String mobileNumber) {
		return mobileNumber != null && !mobileNumber.trim().isEmpty();
	}

	public String[] extractEmailSubjectAndBody(String rawMessage) {
		String safeMessage = StringUtils.defaultString(rawMessage);
		int startIdx = safeMessage.indexOf("<h2>");
		int endIdx = safeMessage.indexOf("</h2>");
		if (startIdx >= 0 && endIdx > startIdx) {
			String subject = safeMessage.substring(startIdx + 4, endIdx);
			String body = safeMessage.substring(endIdx + 5);
			return new String[] { subject, body };
		}
		return new String[] { "", safeMessage };
	}

	public String resolveFallbackRecipientName(User user) {
		if (user != null) {
			if ("EMPLOYEE".equalsIgnoreCase(user.getType())) {
				return "Employee";
			}
			if (user.getRoles() != null) {
				for (Role role : user.getRoles()) {
					if (role != null && role.getCode() != null && !"CITIZEN".equalsIgnoreCase(role.getCode())) {
						return "Employee";
					}
				}
			}
		}
		return "Citizen";
	}

	public String applyDynamicComments(String message, String comments) {
		String safeMessage = StringUtils.defaultString(message);
		if (StringUtils.isBlank(comments)) {
			safeMessage = safeMessage.replaceAll(
					"(?is)(<div[^>]*>\\s*)?(?:Additional\\s+Comments|Remarks)\\s*:?\\s*\\{?(?:Additional Comments|additionalComments|Remarks|remarks|COMMENTS|Reason for Rejection)?\\}?\\s*(</div>|<br\\s*/?>)?",
					"");
			safeMessage = safeMessage.replace("{Additional Comments}", "").replace("{Remarks}", "")
					.replace("{Reason for Rejection}", "");
			return safeMessage.trim();
		}
		return safeMessage.replace("{Additional Comments}", comments).replace("{Remarks}", comments)
				.replace("{Reason for Rejection}", comments);
	}
	
	/**
	 * Send the SMSRequest on the SMSNotification kafka topic
	 * @param smsRequestList The list of SMSRequest to be sent
	 */
	public void sendSMS(List<SMSRequest> smsRequestList) {
		if (Boolean.TRUE.equals(config.getIsSMSEnabled())) {
			if (CollectionUtils.isEmpty(smsRequestList)) {
				return;
			}
			for (SMSRequest smsRequest : smsRequestList) {
				if (smsRequest == null || !hasValidMobileNumber(smsRequest.getMobileNumber())
						|| StringUtils.isEmpty(smsRequest.getMessage())) {
					continue;
				}
				try {
					producer.push(config.getSmsNotifTopic(), smsRequest.getMobileNumber(), smsRequest);
					log.info("SMS Sent! Messages: {}", smsRequest.getMessage());
				} catch (Exception e) {
					log.error("Failed to push SMS notification to Kafka topic {}", config.getSmsNotifTopic(), e);
				}
			}
		}
	}
	
	/**
	 * 
	 * @param applicationStatus
	 * @param localizationMessage
	 * @return message template
	 */
	public String getCustomizedMsgForSMS(String action, String applicationStatus, String localizationMessage, int reqType) {
		StringBuilder builder = new StringBuilder();
		if(reqType == GCConstants.UPDATE_APPLICATION){
			builder.append("WS_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_SMS_MESSAGE");
		}
		if(reqType == GCConstants.MODIFY_CONNECTION){
			builder.append("WS_MODIFY_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_SMS_MESSAGE");
		}
		if (reqType == DISCONNECT_CONNECTION)
		{
			builder.append("WS_DISCONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_SMS_MESSAGE");
		}
		if (reqType == RECONNECTION)
		{
			builder.append("WS_RECONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_SMS_MESSAGE");
		}
		log.info("getting localised SMS template for code " + builder.toString());

		return getMessageTemplate(builder.toString(), localizationMessage);
	}

	/**
	 * 
	 * @param applicationStatus
	 * @param localizationMessage
	 * @return In app message template
	 */
	public String getCustomizedMsgForInApp(String action, String applicationStatus, String localizationMessage, int reqType) {
		StringBuilder builder = new StringBuilder();
		if (reqType == GCConstants.UPDATE_APPLICATION) {
			builder.append("WS_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_APP_MESSAGE");
		}
		if (reqType == GCConstants.MODIFY_CONNECTION) {
			builder.append("WS_MODIFY_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_APP_MESSAGE");
		}
		if (reqType == DISCONNECT_CONNECTION)
		{
			builder.append("WS_DISCONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_APP_MESSAGE");
		}
		if (reqType == RECONNECTION)
		{
			builder.append("WS_RECONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_APP_MESSAGE");
		}
		log.info("getting localised template for code " + builder.toString());
		return getMessageTemplate(builder.toString(), localizationMessage);
	}


	/**
	 *
	 * @param applicationStatus
	 * @param localizationMessage
	 * @return Email message template
	 */
	public String getCustomizedMsgForEmail(String action, String applicationStatus, String localizationMessage, int reqType) {
		StringBuilder builder = new StringBuilder();
		if (reqType == GCConstants.UPDATE_APPLICATION) {
			builder.append("WS_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_EMAIL_MESSAGE");
		}
		if (reqType == GCConstants.MODIFY_CONNECTION) {
			builder.append("WS_MODIFY_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_EMAIL_MESSAGE");
		}
		if (reqType == DISCONNECT_CONNECTION)
		{
			builder.append("WS_DISCONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_EMAIL_MESSAGE");
		}
		if (reqType == RECONNECTION)
		{
			builder.append("WS_RECONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append("_EMAIL_MESSAGE");
		}
		return getMessageTemplate(builder.toString(), localizationMessage);
	}

	/**
	 * 
	 * @param code Code name to fetch the localisation value
	 * @param localizationMessage Localisation message
	 * @return In app message template
	 */
	public String getCustomizedMsg(String code, String localizationMessage) {
		return getMessageTemplate(code, localizationMessage);
	}
	
	/**
	 * Pushes the event request to Kafka Queue.
	 * 
	 * @param request EventRequest Object
	 */
	public void sendEventNotification(EventRequest request) {
		if (request == null || CollectionUtils.isEmpty(request.getEvents())) {
			return;
		}
		try {
			log.info("Pushing Event: {}", request);
			producer.push(config.getSaveUserEventsTopic(), request.getEvents().get(0).getId(), request);
		} catch (Exception e) {
			log.error("Failed to push user event notification to Kafka topic {}", config.getSaveUserEventsTopic(), e);
		}
	}

	public List<EmailRequest> createEmailRequest(GarbageConnectionRequest garbageConnectionRequest, String message, Map<String, String> mobileNumberToEmailId) {
		List<EmailRequest> emailRequest = new LinkedList<>();
		if (StringUtils.isEmpty(message) || CollectionUtils.isEmpty(mobileNumberToEmailId)) {
			return emailRequest;
		}
		for (Map.Entry<String, String> entryset : mobileNumberToEmailId.entrySet()) {
			if (!hasValidEmail(entryset.getValue())) {
				continue;
			}
			String customizedMsg = message.replace("XXXX", StringUtils.defaultString(entryset.getValue()));
			customizedMsg = customizedMsg.replace("{MOBILE_NUMBER}", StringUtils.defaultString(entryset.getKey()));
			String[] subjectAndBody = extractEmailSubjectAndBody(customizedMsg);
			Email emailobj = Email.builder().emailTo(Collections.singleton(entryset.getValue().trim())).isHTML(true)
					.body(subjectAndBody[1]).subject(subjectAndBody[0]).build();
			EmailRequest email = new EmailRequest(
					garbageConnectionRequest != null ? garbageConnectionRequest.getRequestInfo() : null, emailobj);
			emailRequest.add(email);
		}
		return emailRequest;
	}

	/**
	 * Send the EmailRequest on the EmailNotification kafka topic
	 *
	 * @param emailRequestList
	 *            The list of EmailRequest to be sent
	 */
	public void sendEmail(List<EmailRequest> emailRequestList) {

		if (Boolean.TRUE.equals(config.getIsEmailNotificationEnabled())) {
			if (CollectionUtils.isEmpty(emailRequestList)) {
				return;
			}
			for (EmailRequest emailRequest : emailRequestList) {
				if (emailRequest == null || emailRequest.getEmail() == null
						|| CollectionUtils.isEmpty(emailRequest.getEmail().getEmailTo())
						|| StringUtils.isEmpty(emailRequest.getEmail().getBody())) {
					continue;
				}
				Set<String> validEmails = new LinkedHashSet<>();
				for (String emailAddr : emailRequest.getEmail().getEmailTo()) {
					if (hasValidEmail(emailAddr)) {
						validEmails.add(emailAddr.trim());
					}
				}
				if (validEmails.isEmpty()) {
					continue;
				}
				Email filteredEmail = Email.builder()
						.emailTo(validEmails)
						.subject(emailRequest.getEmail().getSubject())
						.body(emailRequest.getEmail().getBody())
						.isHTML(emailRequest.getEmail().isHTML())
						.build();
				EmailRequest filteredReq = new EmailRequest(emailRequest.getRequestInfo(), filteredEmail);
				try {
					producer.push(config.getEmailNotifTopic(), String.valueOf(filteredEmail), filteredReq);
					log.info("EMAIL notification sent to {} recipient(s)", validEmails.size());
				} catch (Exception e) {
					log.error("Failed to push Email notification to Kafka topic {}", config.getEmailNotifTopic(), e);
				}
			}
		}
	}

	public Map<String, String> fetchUserEmailIds(Set<String> mobileNumbers, RequestInfo requestInfo, String tenantId) {
		Map<String, String> mapOfPhnoAndEmailIds = new HashMap<>();
		if (CollectionUtils.isEmpty(mobileNumbers) || requestInfo == null) {
			return mapOfPhnoAndEmailIds;
		}
		StringBuilder uri = new StringBuilder();
		uri.append(config.getUserHost()).append(config.getUserSearchEndpoint());
		Map<String, Object> userSearchRequest = new HashMap<>();
		User userInfoCopy = requestInfo.getUserInfo();
		try {
			User userInfo = getInternalMicroserviceUser(tenantId);
			requestInfo.setUserInfo(userInfo);

			userSearchRequest.put("RequestInfo", requestInfo);
			userSearchRequest.put("tenantId", tenantId);
			userSearchRequest.put("userType", "CITIZEN");
			for (String mobileNo : mobileNumbers) {
				userSearchRequest.put("userName", mobileNo);
				try {
					Object user = serviceRequestRepository.fetchResult(uri, userSearchRequest);
					if (null != user) {
						Object emailObj = JsonPath.read(user, "$.user[0].emailId");
						if (emailObj != null && hasValidEmail(emailObj.toString())) {
							mapOfPhnoAndEmailIds.put(mobileNo, emailObj.toString().trim());
						}
					} else {
						log.error("Service returned null while fetching user for username - {}", mobileNo);
					}
				} catch (Exception e) {
					log.error("Exception while fetching user for username - {}", mobileNo, e);
				}
			}
		} finally {
			requestInfo.setUserInfo(userInfoCopy);
		}
		return mapOfPhnoAndEmailIds;
	}

	public List<String> fetchChannelList(RequestInfo requestInfo, String tenantId, String moduleName, String action){
		List<String> masterData = new ArrayList<>();
		StringBuilder uri = new StringBuilder();
		uri.append(config.getMdmsHost()).append(config.getMdmsUrl());
		if(StringUtils.isEmpty(tenantId))
			return masterData;
		MdmsCriteriaReq mdmsCriteriaReq = getMdmsRequestForChannelList(requestInfo, tenantId.split("\\.")[0]);

		Filter masterDataFilter = filter(
				where(MODULECONSTANT).is(moduleName).and(ACTION).is(action)
		);

		try {
			log.info("MDMDS REquest :  "+mdmsCriteriaReq.getMdmsCriteria());
			Object response = restTemplate.postForObject(uri.toString(), mdmsCriteriaReq, Map.class);
			masterData = JsonPath.parse(response).read("$.MdmsRes.Channel.channelList[?].channelNames[*]", masterDataFilter);
		}catch(Exception e) {
			log.error("Exception while fetching workflow states to ignore: ",e);
		}
		return masterData;
	}

	private MdmsCriteriaReq getMdmsRequestForChannelList(RequestInfo requestInfo, String tenantId){
		MasterDetail masterDetail = new MasterDetail();
		masterDetail.setName(GCConstants.CHANNEL_LIST);
		List<MasterDetail> masterDetailList = new ArrayList<>();
		masterDetailList.add(masterDetail);

		ModuleDetail moduleDetail = new ModuleDetail();
		moduleDetail.setMasterDetails(masterDetailList);
		moduleDetail.setModuleName(CHANNEL);
		List<ModuleDetail> moduleDetailList = new ArrayList<>();
		moduleDetailList.add(moduleDetail);

		MdmsCriteria mdmsCriteria = new MdmsCriteria();
		mdmsCriteria.setTenantId(tenantId);
		mdmsCriteria.setModuleDetails(moduleDetailList);

		MdmsCriteriaReq mdmsCriteriaReq = new MdmsCriteriaReq();
		mdmsCriteriaReq.setMdmsCriteria(mdmsCriteria);
		mdmsCriteriaReq.setRequestInfo(requestInfo);

		return mdmsCriteriaReq;
	}

	/**
	 *
	 * @param tenantId
	 * @return internal microservice user to fetch plain user details
	 */
	public User getInternalMicroserviceUser(String tenantId)
	{
		//Creating role with INTERNAL_MICROSERVICE_ROLE
		Role role = Role.builder()
				.name("Internal Microservice Role").code("INTERNAL_MICROSERVICE_ROLE")
				.tenantId(tenantId).build();

		//Creating userinfo with uuid and role of internal micro service role
		User userInfo = User.builder()
				.uuid(config.getEgovInternalMicroserviceUserUuid())
				.type("SYSTEM")
				.roles(Collections.singletonList(role)).id(0L).build();

		return userInfo;
	}

	/**
	 * @param applicationStatus
	 * @return In app message code
	 */
	public String getCustomizedMsgForInAppForPayment(String action, String applicationStatus, int reqType) {
		StringBuilder builder = new StringBuilder();
		if (reqType == GCConstants.UPDATE_APPLICATION) {
			builder.append("WS_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(APP_MESSAGE);
		}
		if (reqType == GCConstants.MODIFY_CONNECTION) {
			builder.append("WS_MODIFY_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(APP_MESSAGE);
		}
		if (reqType == DISCONNECT_CONNECTION) {
			builder.append("WS_DISCONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(APP_MESSAGE);
		}
		return builder.toString();
	}

	/**
	 * @param applicationStatus
	 * @return message code
	 */
	public String getCustomizedMsgForSMSForPayment(String action, String applicationStatus, int reqType) {
		StringBuilder builder = new StringBuilder();
		if (reqType == GCConstants.UPDATE_APPLICATION) {
			builder.append("WS_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(SMS_MESSAGE);
		}
		if (reqType == GCConstants.MODIFY_CONNECTION) {
			builder.append("WS_MODIFY_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(SMS_MESSAGE);
		}
		if (reqType == DISCONNECT_CONNECTION) {
			builder.append("WS_DISCONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(SMS_MESSAGE);
		}
		return builder.toString();
	}

	/**
	 * @param applicationStatus
	 * @return Email message code
	 */
	public String getCustomizedMsgForEmailForPayment(String action, String applicationStatus, int reqType) {
		StringBuilder builder = new StringBuilder();
		if (reqType == GCConstants.UPDATE_APPLICATION) {
			builder.append("WS_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(EMAIL_MESSAGE);
		}
		if (reqType == GCConstants.MODIFY_CONNECTION) {
			builder.append("WS_MODIFY_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(EMAIL_MESSAGE);
		}
		if (reqType == DISCONNECT_CONNECTION) {
			builder.append("WS_DISCONNECT_").append(action.toUpperCase()).append("_").append(applicationStatus.toUpperCase()).append(EMAIL_MESSAGE);
		}
		return builder.toString();
	}

}
