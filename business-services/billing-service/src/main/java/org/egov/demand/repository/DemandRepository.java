/*
 * eGov suite of products aim to improve the internal efficiency,transparency,
 *    accountability and the service delivery of the government  organizations.
 *
 *     Copyright (C) <2015>  eGovernments Foundation
 *
 *     The updated version of eGov suite of products as by eGovernments Foundation
 *     is available at http://www.egovernments.org
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program. If not, see http://www.gnu.org/licenses/ or
 *     http://www.gnu.org/licenses/gpl.html .
 *
 *     In addition to the terms of the GPL license to be adhered to in using this
 *     program, the following additional terms are to be complied with:
 *
 *         1) All versions of this program, verbatim or modified must carry this
 *            Legal Notice.
 *
 *         2) Any misrepresentation of the origin of the material is prohibited. It
 *            is required that all modified versions of this material be marked in
 *            reasonable ways as different from the original version.
 *
 *         3) This license does not grant any rights to any user of the program
 *            with regards to rights under trademark law for use of the trade names
 *            or trademarks of eGovernments Foundation.
 *
 *   In case of any queries, you can reach eGovernments Foundation at contact@egovernments.org.
 */
package org.egov.demand.repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.*;
import java.util.stream.Collectors;

import org.egov.demand.model.*;
import org.egov.demand.repository.querybuilder.DemandQueryBuilder;
import org.egov.demand.repository.rowmapper.DemandRowMapper;
import org.egov.demand.util.Util;
import org.egov.demand.web.contract.DemandRequest;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;

@Repository
@Slf4j
public class DemandRepository {

	@Autowired
	private JdbcTemplate jdbcTemplate;
	
	@Autowired
	private DemandQueryBuilder demandQueryBuilder;
	
	@Autowired
	private DemandRowMapper demandRowMapper;
	
	@Autowired
	private Util util;
	
	public List<Demand> getDemands(DemandCriteria demandCriteria) {

		List<Object> preparedStatementValues = new ArrayList<>();
		String searchDemandQuery = demandQueryBuilder.getDemandQuery(demandCriteria, preparedStatementValues);
		return jdbcTemplate.query(searchDemandQuery, preparedStatementValues.toArray(), demandRowMapper);
	}
	
	/**
	 * Fetches demand from DB based on a map of business code and set of consumer codes
	 * 
	 * @param businessConsumercodeMap
	 * @param tenantId
	 * @return
	 */
	public List<Demand> getDemandsForConsumerCodes(Map<String, Set<String>> businessConsumercodeMap, String tenantId) {

		List<Object> presparedStmtList = new ArrayList<>();
		String sql = demandQueryBuilder.getDemandQueryForConsumerCodes(businessConsumercodeMap, presparedStmtList,
				tenantId);
		return jdbcTemplate.query(sql, presparedStmtList.toArray(), demandRowMapper);
	}

//	@Transactional
//	public void save(DemandRequest demandRequest) {
//
//		log.debug("DemandRepository save, the request object : " + demandRequest);
//		List<Demand> demands = demandRequest.getDemands();
//		List<DemandDetail> demandDetails = new ArrayList<>();
//		
//		for (Demand demand : demands) {
//			demandDetails.addAll(demand.getDemandDetails());
//		}
//		
//		insertBatch(demands, demandDetails);
//		log.debug("Demands saved >>>> ");
//		insertBatchForAudit(demands, demandDetails);
//	}
	
	@Transactional
	public void save(DemandRequest demandRequest) {

	    log.debug("DemandRepository save, the request object : " + demandRequest);
	    List<Demand> demands = demandRequest.getDemands();
	    List<DemandDetail> demandDetails = new ArrayList<>();

	    for (Demand demand : demands) {
	        for (DemandDetail detail : demand.getDemandDetails()) {

	            // FIX: Apportion service injects ADVANCE details with all fields null.
	            // save() path hits insertBatch directly — same NPE as update() path.
	            // Enrich only null fields — never overwrites valid data.
	            if (detail.getId() == null) {
	                detail.setId(UUID.randomUUID().toString());
	            }
	            if (detail.getDemandId() == null) {
	                detail.setDemandId(demand.getId());
	            }
	            if (detail.getTenantId() == null) {
	                detail.setTenantId(demand.getTenantId());
	            }
	            if (detail.getAuditDetails() == null) {
	                AuditDetails enriched = AuditDetails.builder()
	                        .createdBy(demand.getAuditDetails().getCreatedBy())
	                        .lastModifiedBy(demand.getAuditDetails().getLastModifiedBy())
	                        .createdTime(demand.getAuditDetails().getCreatedTime())
	                        .lastModifiedTime(demand.getAuditDetails().getLastModifiedTime())
	                        .build();
	                detail.setAuditDetails(enriched);
	            }

	            demandDetails.add(detail);
	        }
	    }

	    insertBatch(demands, demandDetails);
	    log.debug("Demands saved >>>> ");
	    insertBatchForAudit(demands, demandDetails);
	}
	
	@Transactional
	public void update(DemandRequest demandRequest, PaymentBackUpdateAudit paymentBackUpdateAudit) {

		List<Demand> demands = demandRequest.getDemands();
		List<Demand> oldDemands = new ArrayList<>();
		List<DemandDetail> oldDemandDetails = new ArrayList<>();
		List<Demand> newDemands = new ArrayList<>();
		List<DemandDetail> newDemandDetails = new ArrayList<>();

		Set<String> demandIdsToLock = demands.stream()
				.map(Demand::getId)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());
		String lockTenantId = demands.get(0).getTenantId();
		if (!CollectionUtils.isEmpty(demandIdsToLock) && lockTenantId != null) {
			List<Object> lockParams = new ArrayList<>();
			String lockQuery = demandQueryBuilder.getDemandLockQuery(demandIdsToLock, lockTenantId, lockParams);
			if (lockQuery != null) {
				jdbcTemplate.queryForList(lockQuery, lockParams.toArray(), String.class);
			}
		}

		DemandCriteria demandCriteria = DemandCriteria.builder()
				.demandId(demands.stream().map(Demand::getId).collect(Collectors.toSet()))
				.tenantId(demands.get(0).getTenantId()).build();
		List<Demand> existingDemands = getDemands(demandCriteria);
		
		log.debug("repository demands "+existingDemands);
		Map<String, Demand> existingDemandMap = existingDemands.stream()
				.collect(Collectors.toMap(Demand::getId, d -> d, (a, b) -> a));
		Map<String, DemandDetail> existingDemandDetailMap = new HashMap<>();
		for (Demand demand : existingDemands) {
			if (!CollectionUtils.isEmpty(demand.getDemandDetails())) {
				for (DemandDetail demandDetail : demand.getDemandDetails()) {
					if (demandDetail.getId() != null) {
						existingDemandDetailMap.put(demandDetail.getId(), demandDetail);
					}
				}
			}
		}

		boolean isNonPaymentUpdate = (paymentBackUpdateAudit == null);
		for (Demand demand : demands) {
			Demand existingDemand = existingDemandMap.get(demand.getId());
			if (existingDemand == null)
				newDemands.add(demand);
			else
				oldDemands.add(demand);
			if (!CollectionUtils.isEmpty(demand.getDemandDetails())) {
				for (DemandDetail demandDetail : demand.getDemandDetails()) {
					DemandDetail existingDetail = existingDemandDetailMap.get(demandDetail.getId());
					if (existingDetail == null) {
						newDemandDetails.add(demandDetail);
					} else {
						if (isNonPaymentUpdate) {
							preserveExistingCollectionAmount(demandDetail, existingDetail);
						}
						oldDemandDetails.add(demandDetail);
					}
				}
			}
			if (isNonPaymentUpdate && existingDemand != null) {
				util.updateDemandPaymentStatus(demand, Boolean.TRUE.equals(existingDemand.getIsPaymentCompleted()));
			}
		}
		
		updateBatch(oldDemands, oldDemandDetails);
		insertBatchForAudit(oldDemands, oldDemandDetails);
		
		if (!newDemands.isEmpty() || !newDemandDetails.isEmpty()) {
			
			insertBatch(newDemands, newDemandDetails);
			insertBatchForAudit(newDemands, newDemandDetails);
		}
		
		if (null != paymentBackUpdateAudit)
			insertBackUpdateForPayment(paymentBackUpdateAudit);
	}

	/**
	 * Prevents stale non-payment updates (e.g. concurrent calculator or fetchBill races)
	 * from reducing committed positive-tax collection amounts.
	 */
	private void preserveExistingCollectionAmount(DemandDetail incoming, DemandDetail existing) {
		BigDecimal existingCollection = existing.getCollectionAmount();
		if (existingCollection == null) {
			return;
		}
		String taxHead = incoming.getTaxHeadMasterCode();
		if (taxHead != null && taxHead.toUpperCase().contains("ADVANCE")) {
			return;
		}
		BigDecimal taxAmount = incoming.getTaxAmount();
		BigDecimal incomingCollection = incoming.getCollectionAmount();
		if (taxAmount != null && taxAmount.compareTo(BigDecimal.ZERO) < 0) {
			if (existingCollection.compareTo(BigDecimal.ZERO) < 0
					&& (incomingCollection == null || incomingCollection.compareTo(BigDecimal.ZERO) == 0)) {
				log.warn("Preserving committed negative collectionAmount {} over stale incoming {} for demandDetailId={}",
						existingCollection, incomingCollection, incoming.getId());
				incoming.setCollectionAmount(existingCollection);
			}
			return;
		}
		if (incomingCollection == null || incomingCollection.compareTo(existingCollection) < 0) {
			log.warn("Preserving committed collectionAmount {} over stale incoming {} for demandDetailId={}",
					existingCollection, incomingCollection, incoming.getId());
			incoming.setCollectionAmount(existingCollection);
		}
	}

	public void insertBatch(List<Demand> newDemands, List<DemandDetail> newDemandDetails) {

		jdbcTemplate.batchUpdate(DemandQueryBuilder.DEMAND_INSERT_QUERY, new BatchPreparedStatementSetter() {
			@Override
			public void setValues(PreparedStatement ps, int rowNum) throws SQLException {
				
				Demand demand = newDemands.get(rowNum);
				String status = demand.getStatus() != null ? demand.getStatus().toString() : null;
				AuditDetails auditDetail = demand.getAuditDetails();
				String payerUuid = null != demand.getPayer() ? demand.getPayer().getUuid() : null;
				ps.setString(1, demand.getId());
				ps.setString(2, demand.getConsumerCode());
				ps.setString(3, demand.getConsumerType());
				ps.setString(4, demand.getBusinessService());
				ps.setString(5, payerUuid);
				ps.setLong(6, demand.getTaxPeriodFrom());
				ps.setLong(7, demand.getTaxPeriodTo());
				ps.setBigDecimal(8, demand.getMinimumAmountPayable());
				ps.setString(9, auditDetail.getCreatedBy());
				ps.setString(10, auditDetail.getLastModifiedBy());
				ps.setLong(11, auditDetail.getCreatedTime());
				ps.setLong(12, auditDetail.getLastModifiedTime());
				ps.setString(13, demand.getTenantId());
				ps.setString(14, status);
				ps.setObject(15, util.getPGObject(demand.getAdditionalDetails()));
				ps.setObject(16, demand.getBillExpiryTime());
				ps.setObject(17, null);
				ps.setObject(18, demand.getIsPaymentCompleted());
			}

			@Override
			public int getBatchSize() {
				return newDemands.size();
			}
		});

		jdbcTemplate.batchUpdate(DemandQueryBuilder.DEMAND_DETAIL_INSERT_QUERY, new BatchPreparedStatementSetter() {
			@Override
			public void setValues(PreparedStatement ps, int rowNum) throws SQLException {
				
				DemandDetail demandDetail = newDemandDetails.get(rowNum);
				AuditDetails auditDetail = demandDetail.getAuditDetails();
				ps.setString(1, demandDetail.getId());
				ps.setString(2, demandDetail.getDemandId());
				ps.setString(3, demandDetail.getTaxHeadMasterCode());
				ps.setBigDecimal(4, demandDetail.getTaxAmount());
				ps.setBigDecimal(5, demandDetail.getCollectionAmount());
				ps.setString(6, auditDetail.getCreatedBy());
				ps.setString(7, auditDetail.getLastModifiedBy());
				ps.setLong(8, auditDetail.getCreatedTime());
				ps.setLong(9, auditDetail.getLastModifiedTime());
				ps.setString(10, demandDetail.getTenantId());
				ps.setObject(11, util.getPGObject(demandDetail.getAdditionalDetails()));
			}

			@Override
			public int getBatchSize() {
				return newDemandDetails.size();
			}
		});
	}
	
	public void updateBatch(List<Demand> oldDemands, List<DemandDetail> oldDemandDetails) {

		jdbcTemplate.batchUpdate(DemandQueryBuilder.DEMAND_UPDATE_QUERY, new BatchPreparedStatementSetter() {

			@Override
			public void setValues(PreparedStatement ps, int rowNum) throws SQLException {
				Demand demand = oldDemands.get(rowNum);

				String status = demand.getStatus() != null ? demand.getStatus().toString() : null;
				String payerUuid = null != demand.getPayer() ? demand.getPayer().getUuid() : null;
				AuditDetails auditDetail = demand.getAuditDetails();

				ps.setString(1, payerUuid);
				ps.setLong(2, demand.getTaxPeriodFrom());
				ps.setLong(3, demand.getTaxPeriodTo());
				ps.setBigDecimal(4, demand.getMinimumAmountPayable());
				ps.setString(5, auditDetail.getLastModifiedBy());
				ps.setLong(6, auditDetail.getLastModifiedTime());
				ps.setString(7, demand.getTenantId());
				ps.setString(8, status);
				ps.setObject(9, util.getPGObject(demand.getAdditionalDetails()));
				ps.setObject(10, demand.getBillExpiryTime());
				ps.setBoolean(11, demand.getIsPaymentCompleted());
				ps.setObject(12, null);
				ps.setString(13, demand.getId());
				ps.setString(14, demand.getTenantId());
				
			}

			@Override
			public int getBatchSize() {
				return oldDemands.size();
			}
		});

		jdbcTemplate.batchUpdate(DemandQueryBuilder.DEMAND_DETAIL_UPDATE_QUERY, new BatchPreparedStatementSetter() {

			@Override
			public void setValues(PreparedStatement ps, int rowNum) throws SQLException {
				DemandDetail demandDetail = oldDemandDetails.get(rowNum);
				AuditDetails auditDetail = demandDetail.getAuditDetails();

				ps.setBigDecimal(1, demandDetail.getTaxAmount());
				ps.setBigDecimal(2, demandDetail.getCollectionAmount());
				ps.setString(3, auditDetail.getLastModifiedBy());
				ps.setLong(4, auditDetail.getLastModifiedTime());
				ps.setObject(5, util.getPGObject(demandDetail.getAdditionalDetails()));
				ps.setString(6, demandDetail.getId());
				ps.setString(7, demandDetail.getDemandId());
				ps.setString(8, demandDetail.getTenantId());
			}

			@Override
			public int getBatchSize() {
				return oldDemandDetails.size();
			}
		});
	}
	
	
	/*
	 * Audit 
	 */
	
	@Transactional
	public void insertBatchForAudit(List<Demand> demands, List<DemandDetail> demandDetails) {

		jdbcTemplate.batchUpdate(DemandQueryBuilder.DEMAND_AUDIT_INSERT_QUERY, new BatchPreparedStatementSetter() {
			
			@Override
			public void setValues(PreparedStatement ps, int rowNum) throws SQLException {

				Demand demand = demands.get(rowNum);
				String status = demand.getStatus() != null ? demand.getStatus().toString() : null;
				AuditDetails auditDetail = demand.getAuditDetails();
				String payerUuid = null != demand.getPayer() ? demand.getPayer().getUuid() : null;
				ps.setString(1, demand.getId());
				ps.setString(2, demand.getConsumerCode());
				ps.setString(3, demand.getConsumerType());
				ps.setString(4, demand.getBusinessService());
				ps.setString(5, payerUuid);
				ps.setLong(6, demand.getTaxPeriodFrom());
				ps.setLong(7, demand.getTaxPeriodTo());
				ps.setBigDecimal(8, demand.getMinimumAmountPayable());
				ps.setString(9, auditDetail.getLastModifiedBy());
				ps.setLong(10, auditDetail.getLastModifiedTime());
				ps.setString(11, demand.getTenantId());
				ps.setString(12, status);
				ps.setObject(13, util.getPGObject(demand.getAdditionalDetails()));
				ps.setString(14, UUID.randomUUID().toString());
				ps.setObject(15, demand.getBillExpiryTime());
				ps.setBoolean(16,demand.getIsPaymentCompleted());
			}

			@Override
			public int getBatchSize() {
				return demands.size();
			}
		});

		jdbcTemplate.batchUpdate(DemandQueryBuilder.DEMAND_DETAIL_AUDIT_INSERT_QUERY,
				new BatchPreparedStatementSetter() {
					@Override
					public void setValues(PreparedStatement ps, int rowNum) throws SQLException {

						DemandDetail demandDetail = demandDetails.get(rowNum);
						AuditDetails auditDetail = demandDetail.getAuditDetails();
						ps.setString(1, demandDetail.getId());
						ps.setString(2, demandDetail.getDemandId());
						ps.setString(3, demandDetail.getTaxHeadMasterCode());
						ps.setBigDecimal(4, demandDetail.getTaxAmount());
						ps.setBigDecimal(5, demandDetail.getCollectionAmount());
						ps.setString(6, auditDetail.getLastModifiedBy());
						ps.setLong(7, auditDetail.getLastModifiedTime());
						ps.setString(8, demandDetail.getTenantId());
						ps.setObject(9, util.getPGObject(demandDetail.getAdditionalDetails()));
						ps.setString(10, UUID.randomUUID().toString());
					}

					@Override
					public int getBatchSize() {
						return demandDetails.size();
					}
				});
	}

	/**
	 *  Persists back-update log from collection
	 *  
	 *  in case of failure or success
	 *  
	 * @param paymentBackUpdateAudit
	 */
	public void insertBackUpdateForPayment(PaymentBackUpdateAudit paymentBackUpdateAudit) {

		long now = System.currentTimeMillis();
		long createdTime = paymentBackUpdateAudit.getCreatedTime() != null
				? paymentBackUpdateAudit.getCreatedTime() : now;
		long lastModifiedTime = paymentBackUpdateAudit.getLastModifiedTime() != null
				? paymentBackUpdateAudit.getLastModifiedTime() : createdTime;

		if (Boolean.TRUE.equals(paymentBackUpdateAudit.getIsBackUpdateSucces())
				&& searchPaymentBackUpdateAudit(paymentBackUpdateAudit) != null) {
			jdbcTemplate.update(DemandQueryBuilder.PAYMENT_BACKUPDATE_AUDIT_UPDATE_QUERY,
					lastModifiedTime,
					paymentBackUpdateAudit.getErrorMessage(),
					paymentBackUpdateAudit.getPaymentId(),
					paymentBackUpdateAudit.getIsBackUpdateSucces(),
					paymentBackUpdateAudit.getIsReceiptCancellation());
			return;
		}

		jdbcTemplate.update(DemandQueryBuilder.PAYMENT_BACKUPDATE_AUDIT_INSERT_QUERY, new PreparedStatementSetter() {
			
			@Override
			public void setValues(PreparedStatement ps) throws SQLException {

				ps.setString(1, paymentBackUpdateAudit.getPaymentId());
				ps.setBoolean(2, paymentBackUpdateAudit.getIsBackUpdateSucces());
				ps.setBoolean(3, paymentBackUpdateAudit.getIsReceiptCancellation());
				ps.setString(4, paymentBackUpdateAudit.getErrorMessage());
				ps.setLong(5, createdTime);
				ps.setLong(6, lastModifiedTime);
			}
		});
	}

	public String searchPaymentBackUpdateAudit(PaymentBackUpdateAudit backUpdateAudit) {

		String paymentId = null;
		Object[] preparedStatementValues = new Object[] {

				backUpdateAudit.getPaymentId(),
				backUpdateAudit.getIsBackUpdateSucces(),
				backUpdateAudit.getIsReceiptCancellation() };

		try {
			paymentId = jdbcTemplate.queryForObject(
					DemandQueryBuilder.PAYMENT_BACKUPDATE_AUDIT_SEARCH_QUERY, preparedStatementValues, 	String.class);
		} catch (DataAccessException e) {
			log.info("No data found for incoming receipt in backupdate log");
		}

		return paymentId;
	}

	public List<String> fetchFailedBackUpdatePaymentIds(Integer limit, Integer maxRetries, Long fromTime, Long toTime) {

		int effectiveLimit = (limit != null && limit > 0) ? limit : 50;
		int effectiveMaxRetries = (maxRetries != null) ? maxRetries : 5;

		StringBuilder query = new StringBuilder(
				"SELECT a.paymentid FROM egbs_payment_backupdate_audit a "
				+ "WHERE a.isbackupdatesuccess = false "
				+ "AND a.isreceiptcancellation = false "
				+ "AND a.paymentid NOT LIKE '% : %' "
				+ "AND NOT EXISTS ("
				+ "  SELECT 1 FROM egbs_payment_backupdate_audit s "
				+ "  WHERE s.paymentid = a.paymentid "
				+ "  AND s.isreceiptcancellation = a.isreceiptcancellation "
				+ "  AND s.isbackupdatesuccess = true"
				+ ") ");

		List<Object> params = new ArrayList<>();
		if (fromTime != null) {
			query.append("AND a.createdtime >= ? ");
			params.add(fromTime);
		}
		if (toTime != null) {
			query.append("AND a.createdtime <= ? ");
			params.add(toTime);
		}

		query.append("GROUP BY a.paymentid ");
		if (effectiveMaxRetries > 0) {
			query.append("HAVING COUNT(*) < ? ");
			params.add(effectiveMaxRetries);
		}
		query.append("ORDER BY MAX(a.createdtime) DESC NULLS LAST LIMIT ?");
		params.add(effectiveLimit);

		log.info("Fetching failed backupdate paymentIds: limit={}, maxRetries={}", effectiveLimit, effectiveMaxRetries);
		return jdbcTemplate.queryForList(query.toString(), params.toArray(), String.class);
	}

	/**
	 * Fetches PAID bill IDs whose linked ACTIVE demands still have positive tax
	 * details with zero collectionAmount (for example, overwritten by concurrent
	 * non-payment demand updates).
	 */
	public List<String> fetchUnsettledPaidBillIds(Integer limit, Long fromTime, Long toTime, String tenantId,
			String businessService) {

		int effectiveLimit = (limit != null && limit > 0) ? limit : 50;

		StringBuilder query = new StringBuilder(
				"SELECT b.id FROM egbs_bill_v1 b "
				+ "INNER JOIN egbs_billdetail_v1 bd ON bd.billid = b.id AND bd.tenantid = b.tenantid "
				+ "INNER JOIN egbs_demand_v1 d ON d.id = bd.demandid AND d.tenantid = bd.tenantid "
				+ "INNER JOIN egbs_demanddetail_v1 dd ON dd.demandid = d.id AND dd.tenantid = d.tenantid "
				+ "WHERE b.status = 'PAID' "
				+ "AND d.status = 'ACTIVE' "
				+ "AND d.ispaymentcompleted = false "
				+ "AND dd.taxamount > 0 "
				+ "AND dd.collectionamount = 0 ");

		List<Object> params = new ArrayList<>();
		if (tenantId != null && !tenantId.trim().isEmpty()) {
			String trimmedTenant = tenantId.trim();
			if (trimmedTenant.split("\\.").length > 1) {
				query.append("AND b.tenantid = ? ");
				params.add(trimmedTenant);
			} else {
				query.append("AND b.tenantid LIKE ? ");
				params.add(trimmedTenant + "%");
			}
		}
		if (businessService != null && !businessService.trim().isEmpty()) {
			query.append("AND bd.businessservice = ? ");
			params.add(businessService.trim());
		}
		if (fromTime != null) {
			query.append("AND b.createddate >= ? ");
			params.add(fromTime);
		}
		if (toTime != null) {
			query.append("AND b.createddate <= ? ");
			params.add(toTime);
		}

		query.append("GROUP BY b.id ORDER BY MAX(b.createddate) DESC NULLS LAST LIMIT ?");
		params.add(effectiveLimit);

		log.info("Fetching unsettled PAID billIds: limit={}, tenantId={}, businessService={}",
				effectiveLimit, tenantId, businessService);
		return jdbcTemplate.queryForList(query.toString(), params.toArray(), String.class);
	}

    public void updateDemandsPayer(UpdateDemandPayerRequest updateDemandPayerRequest){

        List<Demand> demands = getUnpaidDemandsForConsumer(updateDemandPayerRequest);

        if (CollectionUtils.isEmpty(demands)) {
            log.info("No unpaid demands found. Skipping update.");
            return;
        }

        List<String> demandIds = new ArrayList<>();

        for (Demand demand : demands) {
            demandIds.add(demand.getId());
        }

        String placeholders = demandIds.stream()
                .map(id -> "?")
                .collect(Collectors.joining(", "));

        String query = String.format(
                DemandQueryBuilder.DEMAND_PAYER_UPDATE_QUERY,
                placeholders
        );

        List<Object> preparedStmtList = new ArrayList<>();

        preparedStmtList.add(updateDemandPayerRequest.getPayer());
        preparedStmtList.addAll(demandIds);

        jdbcTemplate.update(query, preparedStmtList.toArray());

    }

    public List<Demand> getUnpaidDemandsForConsumer(UpdateDemandPayerRequest request) {

        List<Object> presparedStmtList = new ArrayList<>();
        Set<String> consumers = new HashSet<>();
        consumers.add(request.getConsumer());
        DemandCriteria criteria = DemandCriteria.builder().tenantId(request.getTenant()).consumerCode(consumers).businessService(request.getBusiness()).isPaymentDone(false).build();

        String query = demandQueryBuilder.getDemandQuery(criteria,presparedStmtList);

        return jdbcTemplate.query(query, presparedStmtList.toArray(), demandRowMapper);
    }
}
