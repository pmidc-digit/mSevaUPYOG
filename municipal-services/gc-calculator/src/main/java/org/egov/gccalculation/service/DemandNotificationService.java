package org.egov.gccalculation.service;

import java.io.IOException;
import java.util.*;

import lombok.extern.slf4j.Slf4j;
import org.egov.tracer.model.CustomException;
import org.egov.gccalculation.config.GCCalculationConfiguration;
import org.egov.gccalculation.util.NotificationUtil;
import org.egov.gccalculation.web.models.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import net.minidev.json.JSONArray;

import static org.egov.gccalculation.constants.GCCalculationConstant.*;

@Slf4j
@Service
public class DemandNotificationService {

	@Autowired
	private NotificationUtil util;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private MasterDataService masterDataService;

	@Autowired
	private GCCalculationConfiguration config;

	public void process(DemandNotificationObj notificationObj, String topic) {
		try {
			List<String> configuredChannelNames = util.fetchChannelList(notificationObj.getRequestInfo(),
					notificationObj.getTenantId(), SERVICE_FIELD_VALUE_WS, ACTION_FOR_DEMAND);
			log.info("channel list -> {}", configuredChannelNames);
			if (configuredChannelNames.contains(CHANNEL_NAME_SMS)
					&& Boolean.TRUE.equals(config.getIsSMSEnabled())) {
				List<SMSRequest> smsRequests = new LinkedList<>();
				enrichSMSRequest(notificationObj, smsRequests, topic);
				if (!CollectionUtils.isEmpty(smsRequests)) {
					log.info("Sms Notification Demand :: -> ");
					util.sendSMS(smsRequests);
				}
			}
			if (configuredChannelNames.contains(CHANNEL_NAME_EMAIL)
					&& Boolean.TRUE.equals(config.getIsEmailEnabled())) {
				List<EmailRequest> emailRequests = new LinkedList<>();
				enrichEmailRequest(notificationObj, emailRequests, topic);
				if (!CollectionUtils.isEmpty(emailRequests)) {
					log.info("Email Notification Demand :: -> ");
					util.sendEmail(emailRequests);
				}
			}
		} catch (Exception e) {
			log.error("Error occurred while processing demand notification for tenant {}",
					notificationObj != null ? notificationObj.getTenantId() : null, e);
		}
	}

	@SuppressWarnings("unused")
	private void enrichSMSRequest(DemandNotificationObj notificationObj, List<SMSRequest> smsRequest, String topic) {
		String tenantId = notificationObj.getTenantId();
		String localizationMessage = util.getLocalizationMessages(tenantId, notificationObj.getRequestInfo());
		String messageTemplate = util.getCustomizedMsgForSMS(topic, localizationMessage);
		if (messageTemplate == null || messageTemplate.trim().isEmpty()) {
			return;
		}
		List<NotificationReceiver> receiverList = new ArrayList<>();
		enrichNotificationReceivers(receiverList, notificationObj);
		receiverList.forEach(receiver -> {
			if (receiver == null || !util.hasValidMobileNumber(receiver.getMobileNumber())) {
				return;
			}
			String message = util.getAppliedMsg(receiver, messageTemplate, notificationObj);
			SMSRequest sms = SMSRequest.builder().mobileNumber(receiver.getMobileNumber()).message(message)
					.category(Category.TRANSACTION).build();
			smsRequest.add(sms);
		});
	}

	@SuppressWarnings("unused")
	private void enrichNotificationReceivers(List<NotificationReceiver> receiverList,
			DemandNotificationObj notificationObj) {
		try {
			JSONArray receiver = masterDataService.getMasterListOfReceiver(notificationObj.getRequestInfo(),
					notificationObj.getTenantId());
			if (receiver != null && !receiver.isEmpty()) {
				receiverList.addAll(mapper.readValue(receiver.toJSONString(),
						mapper.getTypeFactory().constructCollectionType(List.class, NotificationReceiver.class)));
			}
		} catch (IOException e) {
			throw new CustomException("PARSING_ERROR", " Notification Receiver List Can Not Be Parsed!!");
		}
	}

	@SuppressWarnings("unused")
	private void enrichEmailRequest(DemandNotificationObj notificationObj, List<EmailRequest> emailRequest, String topic) {
		String tenantId = notificationObj.getTenantId();
		String localizationMessage = util.getLocalizationMessages(tenantId, notificationObj.getRequestInfo());
		String customizedMsg = util.getCustomizedMsgForEmail(topic, localizationMessage);
		if (customizedMsg == null || customizedMsg.trim().isEmpty()) {
			return;
		}
		List<NotificationReceiver> receiverList = new ArrayList<>();
		enrichNotificationReceivers(receiverList, notificationObj);
		receiverList.forEach(receiver -> {
			if (receiver == null || !util.hasValidEmail(receiver.getEmailId())) {
				return;
			}
			String message = util.getAppliedMsg(receiver, customizedMsg, notificationObj);
			String[] subjectAndBody = util.extractEmailSubjectAndBody(message);
			Email emailobj = Email.builder().emailTo(Collections.singleton(receiver.getEmailId())).isHTML(true)
					.body(subjectAndBody[1]).subject(subjectAndBody[0]).build();
			EmailRequest email = new EmailRequest(notificationObj.getRequestInfo(), emailobj);
			emailRequest.add(email);
		});
	}

}
