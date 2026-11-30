package org.egov.garbagecollection.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.egov.common.contract.request.User;
import org.egov.garbagecollection.config.GCConfiguration;
import org.egov.garbagecollection.constants.GCConstants;
import org.egov.garbagecollection.util.GcServicesUtil;
import org.egov.garbagecollection.util.NotificationUtil;
import org.egov.garbagecollection.validator.ValidateProperty;
import org.egov.garbagecollection.web.models.*;
import org.egov.garbagecollection.web.models.users.UserDetailResponse;
import org.egov.garbagecollection.web.models.workflow.ProcessInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

import static org.egov.garbagecollection.constants.GCConstants.*;

@Service
@Slf4j
public class EditNotificationService {

	@Autowired
	private GCConfiguration config;

	@Autowired
	private NotificationUtil notificationUtil;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private WorkflowNotificationService workflowNotificationService;
	
	@Autowired
	private ValidateProperty validateProperty;
	
	@Autowired
	private GcServicesUtil gcServicesUtil;
	

	public void sendEditNotification(GarbageConnectionRequest request) {
		if (request == null || request.getGarbageConnection() == null || request.getRequestInfo() == null) {
			return;
		}
		User userInfoCopy = request.getRequestInfo().getUserInfo();
		try {
			String action = request.getGarbageConnection().getProcessInstance() != null
					? request.getGarbageConnection().getProcessInstance().getAction()
					: null;
			List<String> configuredChannelNames = notificationUtil.fetchChannelList(request.getRequestInfo(),
					request.getGarbageConnection().getTenantId(), GARBAGE_SERVICE_BUSINESS_ID, action);

			Property property;
			try {
				User userInfo = notificationUtil
						.getInternalMicroserviceUser(request.getGarbageConnection().getTenantId());
				request.getRequestInfo().setUserInfo(userInfo);
				property = validateProperty.getOrValidateProperty(request);
			} finally {
				request.getRequestInfo().setUserInfo(userInfoCopy);
			}

			if (configuredChannelNames.contains(CHANNEL_NAME_EVENT)
					&& Boolean.TRUE.equals(config.getIsUserEventsNotificationEnabled())) {
				EventRequest eventRequest = getEventRequest(request, property);
				if (eventRequest != null) {
					notificationUtil.sendEventNotification(eventRequest);
				}
			}
			if (configuredChannelNames.contains(CHANNEL_NAME_SMS)
					&& Boolean.TRUE.equals(config.getIsSMSEnabled())) {
				List<SMSRequest> smsRequests = getSmsRequest(request, property);
				if (!CollectionUtils.isEmpty(smsRequests)) {
					notificationUtil.sendSMS(smsRequests);
				}
			}
		} catch (Exception ex) {
			log.error("Exception when trying to send notification. ", ex);
		}
	}

	private EventRequest getEventRequest(GarbageConnectionRequest waterConnectionRequest, Property property) {
		String localizationMessage = notificationUtil
				.getLocalizationMessages(property.getTenantId(), waterConnectionRequest.getRequestInfo());
		ProcessInstance workflow = waterConnectionRequest.getGarbageConnection().getProcessInstance();

		String workflowAction = workflow != null ? workflow.getAction() : "";
		String code = GCConstants.GC_EDIT_IN_APP;
		if ((!GCConstants.ACTIVATE_CONNECTION.equalsIgnoreCase(workflowAction))
				&& gcServicesUtil.isModifyConnectionRequestForNotification(waterConnectionRequest)) {
			code = GCConstants.GC_MODIFY_IN_APP;
		}
		if ((!GCConstants.ACTIVATE_CONNECTION.equalsIgnoreCase(workflowAction))
				&& (!APPROVE_CONNECTION.equalsIgnoreCase(workflowAction))
				&& gcServicesUtil.isDisconnectConnectionRequest(waterConnectionRequest)) {
			code = WS_DISCONNECT_EDIT_INAPP;
		}

		String message = notificationUtil.getCustomizedMsg(code, localizationMessage);
		if (message == null) {
			message = notificationUtil.getCustomizedMsg(DEFAULT_OBJECT_EDIT_APP_MSG, localizationMessage);
			if (code.equalsIgnoreCase(GCConstants.GC_MODIFY_IN_APP))
				message = notificationUtil.getCustomizedMsg(DEFAULT_OBJECT_MODIFY_APP_MSG, localizationMessage);
		}
		if (message == null || message.trim().isEmpty()) {
			return null;
		}

		Map<String, String> mobileNumbersAndNames = new HashMap<>();
		Map<String, String> mapOfPhoneNoAndUUIDs = new HashMap<>();

		Set<String> ownersMobileNumbers = new HashSet<>();
		if (property != null && !CollectionUtils.isEmpty(property.getOwners())) {
			property.getOwners().forEach(owner -> {
				if (owner != null && owner.getMobileNumber() != null)
					ownersMobileNumbers.add(owner.getMobileNumber());
			});
		}

		//send the notification to the connection holders
		if (!CollectionUtils.isEmpty(waterConnectionRequest.getGarbageConnection().getConnectionHolders())) {
			waterConnectionRequest.getGarbageConnection().getConnectionHolders().forEach(holder -> {
				if (holder != null && !StringUtils.isEmpty(holder.getMobileNumber())) {
					ownersMobileNumbers.add(holder.getMobileNumber());
				}
			});
		}

		for (String mobileNumber : ownersMobileNumbers) {
			UserDetailResponse userDetailResponse = workflowNotificationService.fetchUserByUsername(mobileNumber, waterConnectionRequest.getRequestInfo(), waterConnectionRequest.getGarbageConnection().getTenantId());
			if (userDetailResponse != null && !CollectionUtils.isEmpty(userDetailResponse.getUser())) {
				OwnerInfo user = userDetailResponse.getUser().get(0);
				mobileNumbersAndNames.put(user.getMobileNumber(),
						!StringUtils.isEmpty(user.getName()) ? user.getName() : "Citizen");
				mapOfPhoneNoAndUUIDs.put(user.getMobileNumber(), user.getUuid());
			} else {
				log.info("No User for mobile {} skipping event", mobileNumber);
			}
		}

		//Send the notification to applicant
		if (waterConnectionRequest.getRequestInfo().getUserInfo() != null
				&& !StringUtils.isEmpty(waterConnectionRequest.getRequestInfo().getUserInfo().getMobileNumber())) {
			User reqUser = waterConnectionRequest.getRequestInfo().getUserInfo();
			String name = !StringUtils.isEmpty(reqUser.getName()) ? reqUser.getName()
					: notificationUtil.resolveFallbackRecipientName(reqUser);
			mobileNumbersAndNames.put(reqUser.getMobileNumber(), name);
			mapOfPhoneNoAndUUIDs.put(reqUser.getMobileNumber(), reqUser.getUuid());
		}

		Map<String, String> mobileNumberAndMessage = workflowNotificationService.getMessageForMobileNumber(mobileNumbersAndNames, waterConnectionRequest, message, property);
		Set<String> mobileNumbers = mobileNumberAndMessage.keySet().stream().collect(Collectors.toSet());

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
			Recepient recepient = Recepient.builder().toUsers(toUsers).toRoles(null).build();
			Action action = workflowNotificationService.getActionForEventNotification(mobileNumberAndMessage, mobile,
					waterConnectionRequest, property);
			events.add(Event.builder().tenantId(property.getTenantId())
					.description(mobileNumberAndMessage.get(mobile)).eventType(GCConstants.USREVENTS_EVENT_TYPE)
					.name(GCConstants.USREVENTS_EVENT_NAME).postedBy(GCConstants.USREVENTS_EVENT_POSTEDBY)
					.source(Source.WEBAPP).recepient(recepient).eventDetails(null).actions(action).build());
		}
		if (!CollectionUtils.isEmpty(events)) {
			return EventRequest.builder().requestInfo(waterConnectionRequest.getRequestInfo()).events(events).build();
		} else {
			return null;
		}

	}

	private List<SMSRequest> getSmsRequest(GarbageConnectionRequest waterConnectionRequest, Property property) {
		String localizationMessage = notificationUtil
				.getLocalizationMessages(property.getTenantId(), waterConnectionRequest.getRequestInfo());
		ProcessInstance workflow = waterConnectionRequest.getGarbageConnection().getProcessInstance();

		String workflowAction = workflow != null ? workflow.getAction() : "";
		String code = GCConstants.GC_EDIT_SMS;
		if ((!GCConstants.ACTIVATE_CONNECTION.equalsIgnoreCase(workflowAction))
				&& gcServicesUtil.isModifyConnectionRequestForNotification(waterConnectionRequest)) {
			code = WS_MODIFY_SMS;
		}
		if ((!GCConstants.ACTIVATE_CONNECTION.equalsIgnoreCase(workflowAction))
				&& (!APPROVE_CONNECTION.equalsIgnoreCase(workflowAction))
				&& gcServicesUtil.isDisconnectConnectionRequest(waterConnectionRequest)) {
			code = WS_DISCONNECT_EDIT_SMS;
		}
		
		String message = notificationUtil.getCustomizedMsg(code, localizationMessage);
		if (message == null) {
			message = notificationUtil.getCustomizedMsg(DEFAULT_OBJECT_EDIT_SMS_MSG, localizationMessage);
			if (code.equalsIgnoreCase(GCConstants.GC_MODIFY_SMS))
				message = notificationUtil.getCustomizedMsg(DEFAULT_OBJECT_MODIFY_SMS_MSG, localizationMessage);
		}
		if (message == null || message.trim().isEmpty()) {
			return Collections.emptyList();
		}

		Set<String> ownersUuids = new HashSet<>();
		if (property != null && !CollectionUtils.isEmpty(property.getOwners())) {
			property.getOwners().forEach(owner -> {
				if (owner != null && owner.getUuid() != null) {
					ownersUuids.add(owner.getUuid());
				}
			});
		}

		//send the notification to the connection holders
		if (!CollectionUtils.isEmpty(waterConnectionRequest.getGarbageConnection().getConnectionHolders())) {
			waterConnectionRequest.getGarbageConnection().getConnectionHolders().forEach(holder -> {
				if (holder != null && !org.apache.commons.lang.StringUtils.isEmpty(holder.getUuid())) {
					ownersUuids.add(holder.getUuid());
				}
			});
		}

		Map<String, String> mobileNumbersAndNames = new HashMap<>();
		if (!ownersUuids.isEmpty()) {
			UserDetailResponse userDetailResponse = workflowNotificationService.fetchUserByUUID(ownersUuids,
					waterConnectionRequest.getRequestInfo(), waterConnectionRequest.getGarbageConnection().getTenantId());
			if (userDetailResponse != null && !CollectionUtils.isEmpty(userDetailResponse.getUser())) {
				for (OwnerInfo user : userDetailResponse.getUser()) {
					if (user != null && notificationUtil.hasValidMobileNumber(user.getMobileNumber())) {
						mobileNumbersAndNames.put(user.getMobileNumber(),
								!StringUtils.isEmpty(user.getName()) ? user.getName() : "Citizen");
					}
				}
			}
		}

		//Send the notification to applicant
		if (waterConnectionRequest.getRequestInfo().getUserInfo() != null
				&& !org.apache.commons.lang.StringUtils.isEmpty(waterConnectionRequest.getRequestInfo().getUserInfo().getMobileNumber())) {
			User reqUser = waterConnectionRequest.getRequestInfo().getUserInfo();
			String name = !StringUtils.isEmpty(reqUser.getName()) ? reqUser.getName()
					: notificationUtil.resolveFallbackRecipientName(reqUser);
			mobileNumbersAndNames.put(reqUser.getMobileNumber(), name);
		}

		Map<String, String> mobileNumberAndMessage = workflowNotificationService
				.getMessageForMobileNumber(mobileNumbersAndNames, waterConnectionRequest, message, property);
		List<SMSRequest> smsRequest = new ArrayList<>();
		mobileNumberAndMessage.forEach((mobileNumber, msg) -> {
			SMSRequest req = SMSRequest.builder().mobileNumber(mobileNumber).message(msg).category(Category.NOTIFICATION).build();
			smsRequest.add(req);
		});
		return smsRequest;
	}
}
