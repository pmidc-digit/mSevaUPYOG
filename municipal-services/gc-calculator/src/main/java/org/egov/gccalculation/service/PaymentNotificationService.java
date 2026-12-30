package org.egov.gccalculation.service;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Map.Entry;

import org.egov.common.contract.request.RequestInfo;
import org.egov.gccalculation.constants.GCCalculationConstant;
import org.egov.tracer.model.CustomException;
import org.egov.gccalculation.config.GCCalculationConfiguration;
import org.egov.gccalculation.repository.ServiceRequestRepository;
import org.egov.gccalculation.util.CalculatorUtil;
import org.egov.gccalculation.util.NotificationUtil;
import org.egov.gccalculation.util.GCCalculationUtil;
import org.egov.gccalculation.web.models.*;
import org.egov.gccalculation.web.models.users.User;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;

import lombok.extern.slf4j.Slf4j;

import static org.egov.gccalculation.constants.GCCalculationConstant.*;
import static org.springframework.util.StringUtils.capitalize;

@Component
@Slf4j
public class PaymentNotificationService {

	@Autowired
	private CalculatorUtil calculatorUtil;

	@Autowired
	private NotificationUtil notificationUtil;

	@Autowired
	private GCCalculationConfiguration config;

	@Autowired
	private ServiceRequestRepository serviceRequestRepository;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private GCCalculationUtil wSCalculationUtil;


	String tenantId = "tenantId";
	String serviceName = "serviceName";
	String consumerCode = "consumerCode";
	String totalBillAmount = "billAmount";
	String dueDate = "dueDate";

	String applicationNumberReplacer = "$applicationNumber";

	/**
	 * @param record record is bill response.
	 * @param topic  topic is bill generation topic for water.
	 */
	@SuppressWarnings("unchecked")
	public void process(HashMap<String, Object> record, String topic) {
		if (record == null) {
			return;
		}
		RequestInfo requestInfo = null;
		org.egov.common.contract.request.User userInfoCopy = null;
		try {
			HashMap<String, Object> billRes = (HashMap<String, Object>) record.get("billResponse");
			if (billRes == null) {
				return;
			}
			String jsonString = new JSONObject(billRes).toString();
			DocumentContext context = JsonPath.parse(jsonString);
			HashMap<String, String> mappedRecord = mapRecords(context);
			Map<String, Object> info = (Map<String, Object>) record.get("requestInfo");
			requestInfo = mapper.convertValue(info, RequestInfo.class);
			if (requestInfo == null) {
				requestInfo = new RequestInfo();
			}

			userInfoCopy = requestInfo.getUserInfo();
			String searchTenantId = userInfoCopy != null && !StringUtils.isEmpty(userInfoCopy.getTenantId())
					? userInfoCopy.getTenantId()
					: mappedRecord.get(tenantId);
			org.egov.common.contract.request.User userInfo = notificationUtil.getInternalMicroserviceUser(searchTenantId);
			requestInfo.setUserInfo(userInfo);

			List<GarbageConnection> waterConnectionList = calculatorUtil.getWaterConnection(requestInfo,
					mappedRecord.get(consumerCode), mappedRecord.get(tenantId));
			if (CollectionUtils.isEmpty(waterConnectionList)) {
				log.info("No garbage connection found for consumerCode {}", mappedRecord.get(consumerCode));
				return;
			}
			GarbageConnection waterConnection = waterConnectionList.get(waterConnectionList.size() - 1);
			GarbageConnectionRequest waterConnectionRequest = GarbageConnectionRequest.builder()
					.waterConnection(waterConnection).requestInfo(requestInfo).build();

			Property property = wSCalculationUtil.getProperty(waterConnectionRequest);

			requestInfo.setUserInfo(userInfoCopy);

			String actionName = waterConnection.getProcessInstance() != null
					? waterConnection.getProcessInstance().getAction()
					: null;
			List<String> configuredChannelNames = notificationUtil.fetchChannelList(
					waterConnectionRequest.getRequestInfo(), waterConnection.getTenantId(),
					GCCalculationConstant.SERVICE_FIELD_VALUE_WS, actionName);

			if (configuredChannelNames.contains(CHANNEL_NAME_EVENT)
					&& Boolean.TRUE.equals(config.getIsUserEventsNotificationEnabled())
					&& GCCalculationConstant.SERVICE_FIELD_VALUE_WS.equalsIgnoreCase(mappedRecord.get(serviceName))) {
				EventRequest eventRequest = getEventRequest(mappedRecord, waterConnectionRequest, topic, property);
				if (eventRequest != null) {
					log.info("In App Notification :: -> {}", mapper.writeValueAsString(eventRequest));
					notificationUtil.sendEventNotification(eventRequest);
				}
			}

			if (configuredChannelNames.contains(CHANNEL_NAME_SMS)
					&& Boolean.TRUE.equals(config.getIsSMSEnabled())
					&& GCCalculationConstant.SERVICE_FIELD_VALUE_WS.equalsIgnoreCase(mappedRecord.get(serviceName))) {
				List<SMSRequest> smsRequests = getSmsRequest(mappedRecord, waterConnectionRequest, topic, property);
				if (!CollectionUtils.isEmpty(smsRequests)) {
					log.info("SMS Notification :: -> {}", mapper.writeValueAsString(smsRequests));
					notificationUtil.sendSMS(smsRequests);
				}
			}

		} catch (Exception ex) {
			log.error("Error occurred while processing the record: ", ex);
		} finally {
			if (requestInfo != null && userInfoCopy != null) {
				requestInfo.setUserInfo(userInfoCopy);
			}
		}
	}

	private Map<String, String> collectRecipientMobileAndNames(GarbageConnectionRequest waterConnectionRequest,
			Property property) {
		Map<String, String> mobileNumbersAndNames = new HashMap<>();
		if (property != null && !CollectionUtils.isEmpty(property.getOwners())) {
			property.getOwners().forEach(owner -> {
				if (owner != null && notificationUtil.hasValidMobileNumber(owner.getMobileNumber())) {
					mobileNumbersAndNames.put(owner.getMobileNumber(),
							StringUtils.isEmpty(owner.getName()) ? "Citizen" : owner.getName());
				}
			});
		}
		if (waterConnectionRequest.getWaterConnection() != null
				&& !CollectionUtils.isEmpty(waterConnectionRequest.getWaterConnection().getConnectionHolders())) {
			waterConnectionRequest.getWaterConnection().getConnectionHolders().forEach(holder -> {
				if (holder != null && notificationUtil.hasValidMobileNumber(holder.getMobileNumber())) {
					mobileNumbersAndNames.put(holder.getMobileNumber(),
							StringUtils.isEmpty(holder.getName()) ? "Citizen" : holder.getName());
				}
			});
		}
		if (waterConnectionRequest.getRequestInfo() != null
				&& waterConnectionRequest.getRequestInfo().getUserInfo() != null) {
			org.egov.common.contract.request.User reqUser = waterConnectionRequest.getRequestInfo().getUserInfo();
			if (notificationUtil.hasValidMobileNumber(reqUser.getMobileNumber())) {
				String defaultName = resolveFallbackRecipientName(reqUser.getType(), reqUser.getRoles());
				mobileNumbersAndNames.put(reqUser.getMobileNumber(),
						StringUtils.isEmpty(reqUser.getName()) ? defaultName : reqUser.getName());
			}
		}
		return mobileNumbersAndNames;
	}

	private String resolveFallbackRecipientName(String userType, List<org.egov.common.contract.request.Role> roles) {
		if ("EMPLOYEE".equalsIgnoreCase(userType)) {
			return "Employee";
		}
		if (roles != null) {
			for (org.egov.common.contract.request.Role role : roles) {
				if (role != null && role.getCode() != null && !"CITIZEN".equalsIgnoreCase(role.getCode())) {
					return "Employee";
				}
			}
		}
		return "Citizen";
	}

	private EventRequest getEventRequest(HashMap<String, String> mappedRecord, GarbageConnectionRequest waterConnectionRequest, String topic,
										 Property property) {

		// If bill amount is 0 then do not send any notification
		if (mappedRecord.get(totalBillAmount) == null || Double.parseDouble(mappedRecord.get(totalBillAmount)) == 0.0)
			return null;

		String localizationMessage = notificationUtil.getLocalizationMessages(mappedRecord.get(tenantId), waterConnectionRequest.getRequestInfo());
		String message = notificationUtil.getCustomizedMsgForInApp(topic, localizationMessage);
		if (message == null || message.trim().isEmpty()) {
			return null;
		}
		Map<String, String> mobileNumbersAndNames = collectRecipientMobileAndNames(waterConnectionRequest, property);

		Map<String, String> mobileNumberAndMessage = getMessageForMobileNumber(mobileNumbersAndNames, mappedRecord,
				message);
		Set<String> mobileNumbers = new HashSet<>(mobileNumberAndMessage.keySet());
		String propTenantId = property != null && property.getTenantId() != null ? property.getTenantId()
				: mappedRecord.get(tenantId);
		Map<String, String> mapOfPhoneNoAndUUIDs = fetchUserUUIDs(mobileNumbers, waterConnectionRequest.getRequestInfo(),
				propTenantId);
		if (CollectionUtils.isEmpty(mapOfPhoneNoAndUUIDs.keySet())) {
			log.info("UUID search failed!");
		}
		List<Event> events = new ArrayList<>();
		for (String mobile : mobileNumbers) {
			if (null == mapOfPhoneNoAndUUIDs.get(mobile) || null == mobileNumberAndMessage.get(mobile)) {
				log.error("No UUID/SMS for mobile {} skipping event", mobile);
				continue;
			}
			List<String> toUsers = new ArrayList<>();
			toUsers.add(mapOfPhoneNoAndUUIDs.get(mobile));
			Recipient recepient = Recipient.builder().toUsers(toUsers).toRoles(null).build();
			List<ActionItem> items = new ArrayList<>();
			String connectionNo = org.apache.commons.lang3.StringUtils
					.defaultString(waterConnectionRequest.getWaterConnection().getConnectionNo());
			String actionLink = org.apache.commons.lang3.StringUtils.defaultString(config.getBillDetailsLink())
					.replace("$consumerCode", connectionNo.replace("/", "+"))
					.replace("$tenantId", org.apache.commons.lang3.StringUtils.defaultString(propTenantId))
					.replace("$consumerName",
							org.apache.commons.lang3.StringUtils.defaultString(mobileNumbersAndNames.get(mobile)));

			actionLink = org.apache.commons.lang3.StringUtils.defaultString(config.getNotificationUrl()) + actionLink;
			ActionItem item = ActionItem.builder().actionUrl(actionLink).code(config.getPayCode()).build();
			items.add(item);
			Action action = Action.builder().actionUrls(items).build();
			events.add(Event.builder().tenantId(propTenantId)
					.description(mobileNumberAndMessage.get(mobile))
					.eventType(GCCalculationConstant.USREVENTS_EVENT_TYPE)
					.name(GCCalculationConstant.USREVENTS_EVENT_NAME)
					.postedBy(GCCalculationConstant.USREVENTS_EVENT_POSTEDBY).source(Source.WEBAPP).recepient(recepient)
					.eventDetails(null).actions(action).build());
		}
		if (!CollectionUtils.isEmpty(events)) {
			return EventRequest.builder().requestInfo(waterConnectionRequest.getRequestInfo()).events(events).build();
		} else {
			return null;
		}
	}

	/**
	 * @param mappedRecord           List of MapperRecord
	 * @param waterConnectionRequest WaterCs connectionRequest Object
	 * @param topic                  Name of the Topic
	 * @param property               Property object
	 * @return Returns theList of SMSRequests
	 */
	private List<SMSRequest> getSmsRequest(HashMap<String, String> mappedRecord, GarbageConnectionRequest waterConnectionRequest, String topic,
										   Property property) {

		// If bill amount is 0 then do not send any notification
		if (mappedRecord.get(totalBillAmount) == null || Double.parseDouble(mappedRecord.get(totalBillAmount)) == 0.0)
			return Collections.emptyList();

		String localizationMessage = notificationUtil.getLocalizationMessages(mappedRecord.get(tenantId), waterConnectionRequest.getRequestInfo());
		String message = notificationUtil.getCustomizedMsgForSMS(topic, localizationMessage);
		if (message == null || message.trim().isEmpty()) {
			return Collections.emptyList();
		}
		Map<String, String> mobileNumbersAndNames = collectRecipientMobileAndNames(waterConnectionRequest, property);
		Map<String, String> mobileNumberAndMessage = getMessageForMobileNumber(mobileNumbersAndNames, mappedRecord,
				message);
		List<SMSRequest> smsRequest = new ArrayList<>();
		String connectionNo = org.apache.commons.lang3.StringUtils
				.defaultString(waterConnectionRequest.getWaterConnection().getConnectionNo());
		String propTenantId = property != null && property.getTenantId() != null ? property.getTenantId()
				: mappedRecord.get(tenantId);

		mobileNumberAndMessage.forEach((mobileNumber, msg) -> {
			if (msg != null && msg.contains("{Link to Bill}")) {
				String actionLink = org.apache.commons.lang3.StringUtils.defaultString(config.getBillDetailsLink())
						.replace("$consumerCode", connectionNo.replace("/", "+"))
						.replace("$tenantId", org.apache.commons.lang3.StringUtils.defaultString(propTenantId))
						.replace("$consumerName",
								org.apache.commons.lang3.StringUtils.defaultString(mobileNumbersAndNames.get(mobileNumber)));
				actionLink = org.apache.commons.lang3.StringUtils.defaultString(config.getNotificationUrl()) + actionLink;
				actionLink = notificationUtil.getShortnerURL(actionLink);
				msg = msg.replace("{Link to Bill}", org.apache.commons.lang3.StringUtils.defaultString(actionLink));
			}
			SMSRequest req = SMSRequest.builder().mobileNumber(mobileNumber).message(msg).category(Category.TRANSACTION).build();
			smsRequest.add(req);
		});
		return smsRequest;
	}

	public Map<String, String> getMessageForMobileNumber(Map<String, String> mobileNumbersAndNames,
														 HashMap<String, String> mapRecords, String message) {
		Map<String, String> messageToReturn = new HashMap<>();
		if (message == null || CollectionUtils.isEmpty(mobileNumbersAndNames)) {
			return messageToReturn;
		}
		String billAmt = mapRecords != null ? org.apache.commons.lang3.StringUtils.defaultString(mapRecords.get(totalBillAmount)) : "";
		String billDueDate = mapRecords != null ? org.apache.commons.lang3.StringUtils.defaultString(mapRecords.get(dueDate)) : "";
		for (Entry<String, String> mobileAndName : mobileNumbersAndNames.entrySet()) {
			String messageToReplace = message;
			if (messageToReplace.contains("{Owner Name}"))
				messageToReplace = messageToReplace.replace("{Owner Name}",
						org.apache.commons.lang3.StringUtils.defaultString(mobileAndName.getValue(), "Citizen"));
			if (messageToReplace.contains("{Service}"))
				messageToReplace = messageToReplace.replace("{Service}", GCCalculationConstant.SERVICE_FIELD_VALUE_WS);
			if (messageToReplace.contains("{bill amount}"))
				messageToReplace = messageToReplace.replace("{bill amount}", billAmt);
			if (messageToReplace.contains("{Due Date}"))
				messageToReplace = messageToReplace.replace("{Due Date}", billDueDate);
			messageToReturn.put(mobileAndName.getKey(), messageToReplace);
		}
		return messageToReturn;
	}


	/**
	 * @param context - DocumentContext object
	 * @return - Returns Map of records
	 */
	public HashMap<String, String> mapRecords(DocumentContext context) {
		try {
			HashMap<String, String> mappedRecord = new HashMap<>();
			mappedRecord.put(tenantId, context.read("$.Bill[0].billDetails[0].tenantId"));
			mappedRecord.put(serviceName, context.read("$.Bill[0].businessService"));
			mappedRecord.put(consumerCode, context.read("$.Bill[0].consumerCode"));
			mappedRecord.put(totalBillAmount, context.read("$.Bill[0].totalAmount").toString());
			mappedRecord.put(dueDate, getLatestBillDetails(mapper.writeValueAsString(context.read("$.Bill[0].billDetails"))));
			return mappedRecord;
		} catch (Exception ex) {
			log.error("", ex);
			throw new CustomException("EG_GC_BILLING_SERVER_ERROR", "Unable to fetch values from billing service");
		}
	}

	private String getLatestBillDetails(String billDetails) {
		DateFormat formatter = new SimpleDateFormat("dd/MM/yyyy");
		log.debug("Bill Details : -> {}", billDetails);
		JSONArray jsonArray = new JSONArray(billDetails);
		ArrayList<Long> billDates = new ArrayList<>();
		for (int i = 0; i < jsonArray.length(); i++) {
			JSONObject jsonObj = jsonArray.getJSONObject(i);
			Object expiryObj = jsonObj.opt("expiryDate");
			if (expiryObj instanceof Number) {
				billDates.add(((Number) expiryObj).longValue());
			}
		}
		if (billDates.isEmpty()) {
			return "";
		}
		billDates.sort(Collections.reverseOrder());

		return formatter.format(billDates.get(0));
	}

	/**
	 * Fetches UUIDs of CITIZEN based on the phone number.
	 *
	 * @param mobileNumbers - Mobile Number
	 * @param requestInfo   - Request Info Object
	 * @param tenantId      - Tenant Id
	 * @return - Returns map of User Details
	 */
	private Map<String, String> fetchUserUUIDs(Set<String> mobileNumbers, RequestInfo requestInfo, String tenantId) {
		Map<String, String> mapOfPhoneNoAndUUIDs = new HashMap<>();
		StringBuilder uri = new StringBuilder();
		uri.append(config.getUserHost()).append(config.getUserSearchEndpoint());
		Map<String, Object> userSearchRequest = new HashMap<>();
		userSearchRequest.put("RequestInfo", requestInfo);
		userSearchRequest.put("tenantId", tenantId);
		userSearchRequest.put("userType", "CITIZEN");
		for (String mobileNo : mobileNumbers) {
			userSearchRequest.put("userName", mobileNo);
			try {
				Object user = serviceRequestRepository.fetchResult(uri, userSearchRequest);
				if (null != user) {
					String uuid = JsonPath.read(user, "$.user[0].uuid");
					mapOfPhoneNoAndUUIDs.put(mobileNo, uuid);
				} else {
					log.error("Service returned null while fetching user");
				}
			} catch (Exception e) {
				log.error("Exception trace: ", e);
			}
		}
		return mapOfPhoneNoAndUUIDs;
	}

	/**
	 * Returns message template with replaced placeholders
	 * for Bill Generation Success/Failure Notification
	 *
	 * @param message - Request Info Object
	 * @param user -User object notification will be sent to
	 * @return message after replacing placeholder with values
	 *
	 */
	public String getBillNotificationMessage(String message, Map<String, Object> masterMap, User user) {
		if (StringUtils.isEmpty(message) || user == null) {
			return message;
		}
		String fallbackName = resolveFallbackRecipientName(user.getType(), user.getRoles());
		String name = !StringUtils.isEmpty(user.getName()) ? user.getName() : fallbackName;
		if (message.contains("{Name}"))
			message = message.replace("{Name}", name);
		if (message.contains("{Service}"))
			message = message.replace("{Service}", GCCalculationConstant.SERVICE_FIELD_VALUE_WS);
		if (message.contains("{ULB}")) {
			String ulb = "";
			if (user.getTenantId() != null) {
				String[] tenantParts = user.getTenantId().split("\\.");
				if (tenantParts.length > 1) {
					ulb = capitalize(tenantParts[1]);
				} else if (tenantParts.length == 1) {
					ulb = capitalize(tenantParts[0]);
				}
			}
			message = message.replace("{ULB}", ulb);
		}
		if (message.contains("{billing cycle}")) {
			String billingCycle = org.apache.commons.lang3.StringUtils
					.defaultString(calculatorUtil.getBillingCycle(masterMap));
			message = message.replace("{billing cycle}", billingCycle);
		}

		return message;

	}

	/**
	 * Sends Bill Generation Success/Failure Notification
	 *
	 * @param requestInfo - Request Info Object
	 * @param uuid - Uuid of the user notification will be sent to
	 * @param tenantId - Tenant Id
	 * @param isSuccess - Whether Bill generation was a success or failure
	 *
	 */
	public void sendBillNotification(RequestInfo requestInfo, String uuid, String tenantId, Map<String, Object> masterMap, Boolean isSuccess) {
		try {
			log.info("Sending Bill Notification");
			List<String> configuredChannelNames = notificationUtil.fetchChannelList(requestInfo, tenantId,
					SERVICE_FIELD_VALUE_WS, ACTION_FOR_BILL);

			User user = notificationUtil.fetchUserByUUID(uuid, requestInfo, tenantId);
			if (user == null) {
				log.info("No user found for uuid - {}", uuid);
				return;
			}
			boolean successFlag = Boolean.TRUE.equals(isSuccess);
			if (configuredChannelNames.contains(CHANNEL_NAME_SMS)
					&& Boolean.TRUE.equals(config.getIsSMSEnabled())
					&& notificationUtil.hasValidMobileNumber(user.getMobileNumber())) {
				String localizationMessage = notificationUtil.getLocalizationMessages(tenantId, requestInfo);
				String messageString = successFlag
						? notificationUtil.getMessageTemplate(BILL_SUCCESS_MESSAGE_SMS, localizationMessage)
						: notificationUtil.getMessageTemplate(BILL_FAILURE_MESSAGE_SMS, localizationMessage);
				if (!StringUtils.isEmpty(messageString)) {
					messageString = getBillNotificationMessage(messageString, masterMap, user);
					SMSRequest req = SMSRequest.builder().mobileNumber(user.getMobileNumber()).message(messageString)
							.category(Category.NOTIFICATION).build();
					notificationUtil.sendSMS(Collections.singletonList(req));
				}
			}

			if (configuredChannelNames.contains(CHANNEL_NAME_EMAIL)
					&& Boolean.TRUE.equals(config.getIsEmailEnabled())
					&& notificationUtil.hasValidEmail(user.getEmailId())) {
				String localizationMessage = notificationUtil.getLocalizationMessages(tenantId, requestInfo);
				String messageString = successFlag
						? notificationUtil.getMessageTemplate(BILL_SUCCESS_MESSAGE_EMAIL, localizationMessage)
						: notificationUtil.getMessageTemplate(BILL_FAILURE_MESSAGE_EMAIL, localizationMessage);
				if (!StringUtils.isEmpty(messageString)) {
					String customizedMsg = getBillNotificationMessage(messageString, masterMap, user);
					String[] subjectAndBody = notificationUtil.extractEmailSubjectAndBody(customizedMsg);
					Email emailobj = Email.builder().emailTo(Collections.singleton(user.getEmailId())).isHTML(true)
							.body(subjectAndBody[1]).subject(subjectAndBody[0]).build();
					EmailRequest email = new EmailRequest(requestInfo, emailobj);
					notificationUtil.sendEmail(Collections.singletonList(email));
				}
			}
		} catch (Exception e) {
			log.error("Error occurred while sending bill notification for uuid {} tenantId {}", uuid, tenantId, e);
		}
	}


}
