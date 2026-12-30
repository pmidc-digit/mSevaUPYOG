package org.egov.gccalculation.service;


import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.gccalculation.web.models.AuditDetails;
import org.egov.gccalculation.web.models.Connection;
import org.egov.gccalculation.web.models.GarbageConnection;
import org.egov.gccalculation.web.models.MeterConnectionRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import static org.egov.gccalculation.constants.GCCalculationConstant.*;

@Service
public class EnrichmentService {

	/**
	 * Enriches the incoming createRequest
	 * 
	 * @param meterConnectionRequest The create request for the meter reading
	 */
	@Autowired
	private ObjectMapper mapper;

	public void enrichMeterReadingRequest(MeterConnectionRequest meterConnectionRequest) {
		String uuid = meterConnectionRequest.getRequestInfo() != null
				&& meterConnectionRequest.getRequestInfo().getUserInfo() != null
						? meterConnectionRequest.getRequestInfo().getUserInfo().getUuid()
						: null;
		AuditDetails auditDetails = getAuditDetails(uuid, true);
		meterConnectionRequest.getMeterReading().setId(UUID.randomUUID().toString());
		if (meterConnectionRequest.getMeterReading().getLastReadingDate() == null
				|| meterConnectionRequest.getMeterReading().getLastReadingDate() == 0) {
			Long lastReadingDate = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30);
			meterConnectionRequest.getMeterReading().setLastReadingDate(lastReadingDate);
		}
		meterConnectionRequest.getMeterReading().setAuditDetails(auditDetails);
	}
	
	/**
     * Method to return auditDetails for create/update flows
     *
     * @param by - UUID of the User
     * @param isCreate - TRUE in case of create scenario and FALSE for modify scenario.
     * @return AuditDetails
     */
    public AuditDetails getAuditDetails(String by, Boolean isCreate) {
        Long time = System.currentTimeMillis();
        if(isCreate)
            return AuditDetails.builder().createdBy(by).lastModifiedBy(by).createdTime(time).lastModifiedTime(time).build();
        else
            return AuditDetails.builder().lastModifiedBy(by).lastModifiedTime(time).build();
    }

	public List<GarbageConnection> filterConnections(List<GarbageConnection> connectionList) {
		HashMap<String, GarbageConnection> connectionHashMap = new HashMap<>();
		if (connectionList == null || connectionList.isEmpty()) {
			return new ArrayList<>();
		}
		connectionList.forEach(connection -> {
			if (connection != null && !StringUtils.isEmpty(connection.getConnectionNo())) {
				GarbageConnection existing = connectionHashMap.get(connection.getConnectionNo());
				if (existing == null && FINAL_CONNECTION_STATES.contains(connection.getApplicationStatus())) {
					connectionHashMap.put(connection.getConnectionNo(), connection);
				} else if (existing != null && FINAL_CONNECTION_STATES.contains(connection.getApplicationStatus())) {
					if (connection.getApplicationStatus().equals(existing.getApplicationStatus())) {
						BigDecimal creationDate1 = extractAppCreatedDate(existing);
						BigDecimal creationDate2 = extractAppCreatedDate(connection);
						if (creationDate1 == null
								|| (creationDate2 != null && creationDate1.compareTo(creationDate2) < 0)) {
							connectionHashMap.put(connection.getConnectionNo(), connection);
						}
					} else if (connection.getApplicationStatus().equals(MODIFIED_FINAL_STATE)) {
						connectionHashMap.put(connection.getConnectionNo(), connection);
					}
				}
			}
		});
		return new ArrayList<>(connectionHashMap.values());
	}

	private BigDecimal extractAppCreatedDate(Connection connection) {
		if (connection == null || connection.getAdditionalDetails() == null) {
			return null;
		}
		HashMap additionalDetail = mapper.convertValue(connection.getAdditionalDetails(), HashMap.class);
		if (additionalDetail == null || additionalDetail.get(APP_CREATED_DATE) == null) {
			return null;
		}
		return new BigDecimal(String.valueOf(additionalDetail.get(APP_CREATED_DATE)));
	}

}
