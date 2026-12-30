package org.egov.garbagecollection.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.egov.garbagecollection.service.DiffService;
import org.egov.garbagecollection.service.GcServiceImpl;
import org.egov.garbagecollection.web.models.GarbageConnectionRequest;
import org.egov.garbagecollection.util.EncryptionDecryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
public class EditWorkFlowNotificationConsumer {
	
	@Autowired
	private ObjectMapper mapper;
	
	@Autowired
	private GcServiceImpl gcServiceImpl;
	
	@Autowired
	private DiffService diffService;

	@Autowired
	EncryptionDecryptionUtil encryptionDecryptionUtil;

	/**
	 * Consumes the water connection record and send the edit notification
	 * 
	 * @param record Received Topic Record
	 * @param topic Name of the Topic
	 */
	@KafkaListener(topics = { "${gc.editnotification.topic}"}, concurrency = "${kafka.consumer.config.concurrency.count}")
	public void listen(final HashMap<String, Object> record, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
		try {
			GarbageConnectionRequest garbageConnectionRequest = mapper.convertValue(record, GarbageConnectionRequest.class);
			if (garbageConnectionRequest == null || garbageConnectionRequest.getGarbageConnection() == null) {
				return;
			}
			Object addDetailsObj = garbageConnectionRequest.getGarbageConnection().getAdditionalDetails();
			Map<?, ?> adddetails = addDetailsObj != null ? mapper.convertValue(addDetailsObj, Map.class) : null;
			if (!garbageConnectionRequest.isOldDataEncryptionRequest()
					&& (adddetails == null || !adddetails.containsKey("meterMakeentry")))
				diffService.checkDifferenceAndSendEditNotification(garbageConnectionRequest);
		}
		catch (Exception ex) {
			StringBuilder builder = new StringBuilder("Error while listening to value: ").append(record)
					.append("on topic: ").append(topic);
			log.error(builder.toString(), ex);
		}
	}

}
