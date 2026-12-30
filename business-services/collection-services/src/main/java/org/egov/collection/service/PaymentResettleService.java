package org.egov.collection.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.egov.collection.config.ApplicationProperties;
import org.egov.collection.model.Payment;
import org.egov.collection.model.PaymentAutoResettleCriteria;
import org.egov.collection.model.PaymentDetail;
import org.egov.collection.model.PaymentRequest;
import org.egov.collection.model.PaymentResettleBatchAudit;
import org.egov.collection.model.PaymentResettleCriteria;
import org.egov.collection.model.PaymentResettleDetailAudit;
import org.egov.collection.model.PaymentSearchCriteria;
import org.egov.collection.producer.CollectionProducer;
import org.egov.collection.repository.BillingServiceRepository;
import org.egov.collection.repository.BillingServiceRepository.DemandDTO;
import org.egov.collection.repository.BillingServiceRepository.DemandDetailDTO;
import org.egov.collection.repository.PaymentRepository;
import org.egov.collection.web.contract.Bill;
import org.egov.collection.web.contract.BillAccountDetail;
import org.egov.collection.web.contract.BillDetail;
import org.egov.collection.web.contract.PaymentAutoResettleRequest;
import org.egov.collection.web.contract.PaymentAutoResettleResponse;
import org.egov.collection.web.contract.PaymentResettleRequest;
import org.egov.collection.web.contract.PaymentResettleResponse;
import org.egov.collection.model.PaymentReplayCriteria;
import org.egov.collection.web.contract.PaymentReplayRequest;
import org.egov.collection.web.contract.PaymentReplayResponse;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;

import org.egov.collection.web.contract.factory.ResponseInfoFactory;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.response.ResponseInfo;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class PaymentResettleService {

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private BillingServiceRepository billingServiceRepository;

	@Autowired
	private CollectionProducer producer;

	@Autowired
	private ApplicationProperties applicationProperties;

	public PaymentResettleResponse resettlePayment(PaymentResettleRequest resettleRequest) {
		if (resettleRequest == null || resettleRequest.getResettleCriteria() == null) {
			throw new CustomException("INVALID_REQUEST", "Resettle criteria cannot be null");
		}

		PaymentResettleCriteria criteria = resettleRequest.getResettleCriteria();
		if (StringUtils.isEmpty(criteria.getTenantId())) {
			throw new CustomException("INVALID_TENANT_ID", "TenantId is mandatory for resettlement");
		}

		if (StringUtils.isEmpty(criteria.getPaymentId()) && StringUtils.isEmpty(criteria.getReceiptNumber())
				&& StringUtils.isEmpty(criteria.getConsumerCode()) && StringUtils.isEmpty(criteria.getBillId())) {
			throw new CustomException("INVALID_CRITERIA",
					"At least one of paymentId, receiptNumber, consumerCode, or billId must be provided");
		}

		// 1. Fetch payment from collection-services repository
		PaymentSearchCriteria searchCriteria = PaymentSearchCriteria.builder()
				.tenantId(criteria.getTenantId())
				.offset(0)
				.limit(applicationProperties.getReceiptsSearchDefaultLimit())
				.build();

		if (!StringUtils.isEmpty(criteria.getPaymentId())) {
			Set<String> ids = new HashSet<>();
			ids.add(criteria.getPaymentId());
			searchCriteria.setIds(ids);
		}
		if (!StringUtils.isEmpty(criteria.getReceiptNumber())) {
			Set<String> receiptNumbers = new HashSet<>();
			receiptNumbers.add(criteria.getReceiptNumber());
			searchCriteria.setReceiptNumbers(receiptNumbers);
		}
		if (!StringUtils.isEmpty(criteria.getConsumerCode())) {
			Set<String> consumerCodes = new HashSet<>();
			consumerCodes.add(criteria.getConsumerCode());
			searchCriteria.setConsumerCodes(consumerCodes);
		}
		if (!StringUtils.isEmpty(criteria.getBillId())) {
			Set<String> billIds = new HashSet<>();
			billIds.add(criteria.getBillId());
			searchCriteria.setBillIds(billIds);
		}
		if (!StringUtils.isEmpty(criteria.getBusinessService())) {
			searchCriteria.setBusinessService(criteria.getBusinessService());
		}

		List<Payment> payments = paymentRepository.fetchPayments(searchCriteria);
		if (CollectionUtils.isEmpty(payments)) {
			throw new CustomException("PAYMENT_NOT_FOUND", "No payment found matching given resettle criteria");
		}

		Payment payment = payments.get(0);
		if (CollectionUtils.isEmpty(payment.getPaymentDetails())) {
			throw new CustomException("INVALID_PAYMENT_DETAILS", "Payment does not contain any payment details");
		}

		PaymentDetail primaryDetail = payment.getPaymentDetails().get(0);
		String originalBillId = primaryDetail.getBillId();
		String receiptNumber = primaryDetail.getReceiptNumber();
		if (StringUtils.isEmpty(originalBillId)) {
			throw new CustomException("INVALID_BILL_ID", "Payment detail does not have an associated bill ID");
		}

		String consumerCode = (primaryDetail.getBill() != null && !StringUtils.isEmpty(primaryDetail.getBill().getConsumerCode()))
				? primaryDetail.getBill().getConsumerCode()
				: criteria.getConsumerCode();

		String businessService = primaryDetail.getBusinessService();
		if (StringUtils.isEmpty(businessService)) {
			businessService = criteria.getBusinessService();
		}

		// 2. Verify live demand settlement state in billing-service before touching bill status
		RequestInfo enrichedRequestInfo = enrichRequestInfoWithSystemRoles(resettleRequest.getRequestInfo(), payment.getTenantId());
		SettlementEvaluation evaluation = evaluateSettlement(enrichedRequestInfo, payment);

		if (evaluation.state == SettlementState.NO_ACTIVE_DEMANDS) {
			throw new CustomException("NO_ACTIVE_DEMANDS", evaluation.reason);
		}
		if (evaluation.state == SettlementState.ALREADY_SETTLED) {
			ResponseInfo responseInfo = ResponseInfoFactory.createResponseInfoFromRequestInfo(resettleRequest.getRequestInfo(), true);
			return PaymentResettleResponse.builder()
					.responseInfo(responseInfo)
					.payment(payment)
					.originalBillId(originalBillId)
					.resettleStatus("SKIPPED")
					.message("No resettlement required: " + evaluation.reason)
					.build();
		}

		// 3. Cancel phantom ACTIVE bill & reactivate original bill only if bill is not already PAID
		String cancelledActiveBillId = null;
		if (evaluation.anyBillNotPaid) {
			cancelledActiveBillId = cancelPhantomActiveBillIfPresent(enrichedRequestInfo, payment.getTenantId(),
					consumerCode, businessService, originalBillId);
			try {
				log.info("Reactivating original bill {} in billing-service", originalBillId);
				billingServiceRepository.reactivateBill(enrichedRequestInfo, originalBillId);
			} catch (Exception e) {
				log.warn("Error while reactivating original bill {}: {}", originalBillId, e.getMessage());
			}
		}

		// 4. Trigger verified demand reconciliation via Kafka payment create topic
		PaymentRequest paymentRequest = new PaymentRequest(enrichedRequestInfo, withReconcileFlag(payment));
		String key = payment.getMobileNumber() + payment.getId();
		producer.producer(applicationProperties.getCreatePaymentTopicName(), key, paymentRequest);
		log.info("Payment settlement event successfully re-produced to Kafka topic {} for payment ID {} (state={})",
				applicationProperties.getCreatePaymentTopicName(), payment.getId(), evaluation.state);

		// 5. Audit the manual resettlement
		String userUuid = (resettleRequest.getRequestInfo() != null && resettleRequest.getRequestInfo().getUserInfo() != null)
				? resettleRequest.getRequestInfo().getUserInfo().getUuid()
				: "SYSTEM";
		String manualBatchId = "MANUAL-" + UUID.randomUUID().toString().substring(0, 8);

		PaymentResettleBatchAudit manualBatchAudit = PaymentResettleBatchAudit.builder()
				.id(UUID.randomUUID().toString())
				.batchId(manualBatchId)
				.tenantId(payment.getTenantId())
				.businessService(businessService)
				.fromTime(System.currentTimeMillis())
				.toTime(System.currentTimeMillis())
				.totalFound(1)
				.totalSettled(1)
				.totalSkipped(0)
				.totalFailed(0)
				.status("COMPLETED")
				.createdTime(System.currentTimeMillis())
				.createdBy(userUuid)
				.build();
		paymentRepository.saveResettleBatchAudit(manualBatchAudit);

		PaymentResettleDetailAudit manualAudit = PaymentResettleDetailAudit.builder()
				.id(UUID.randomUUID().toString())
				.batchId(manualBatchId)
				.paymentId(payment.getId())
				.receiptNumber(receiptNumber)
				.consumerCode(consumerCode)
				.businessService(businessService)
				.billId(originalBillId)
				.tenantId(payment.getTenantId())
				.resettleStatus("SETTLED")
				.failureReason("Manual resettlement initiated" + (cancelledActiveBillId != null ? ", cancelled active bill: " + cancelledActiveBillId : ""))
				.createdTime(System.currentTimeMillis())
				.createdBy(userUuid)
				.build();
		paymentRepository.saveResettleDetailAudit(Collections.singletonList(manualAudit));

		// 6. Build and return response
		ResponseInfo responseInfo = ResponseInfoFactory.createResponseInfoFromRequestInfo(resettleRequest.getRequestInfo(), true);
		String message = "Payment resettlement initiated successfully for Payment ID: " + payment.getId()
				+ (receiptNumber != null ? ", Receipt Number: " + receiptNumber : "")
				+ ", Original Bill ID: " + originalBillId
				+ (cancelledActiveBillId != null ? ", Cancelled Phantom Active Bill ID: " + cancelledActiveBillId : "")
				+ ". Demand and bill settlement event produced to Kafka.";

		return PaymentResettleResponse.builder()
				.responseInfo(responseInfo)
				.payment(payment)
				.originalBillId(originalBillId)
				.cancelledActiveBillId(cancelledActiveBillId)
				.resettleStatus("SUCCESS")
				.message(message)
				.build();
	}

	public PaymentAutoResettleResponse autoResettlePayments(PaymentAutoResettleRequest request) {
		if (request == null) {
			throw new CustomException("INVALID_REQUEST", "Request cannot be null");
		}
		RequestInfo requestInfo = request.getRequestInfo();
		PaymentAutoResettleCriteria criteria = request.getCriteria();
		if (criteria == null) {
			criteria = new PaymentAutoResettleCriteria();
		}

		long bufferMinutes = (criteria.getBufferMinutes() != null && criteria.getBufferMinutes() >= 0)
				? criteria.getBufferMinutes() : 30L;
		long lookbackHours = (criteria.getLookbackHours() != null && criteria.getLookbackHours() > 0)
				? criteria.getLookbackHours() : 24L;

		long toTime = (criteria.getToTime() != null)
				? criteria.getToTime()
				: System.currentTimeMillis() - (bufferMinutes * 60 * 1000L);

		long fromTime = (criteria.getFromTime() != null)
				? criteria.getFromTime()
				: toTime - (lookbackHours * 3600 * 1000L);

		int limit = (criteria.getLimit() != null && criteria.getLimit() > 0)
				? criteria.getLimit() : 50;

		boolean includeUnsettledPaidBills = Boolean.TRUE.equals(criteria.getIncludeUnsettledPaidBills());
		log.info("Starting auto-resettlement check: lookback={} to {}, limit={}, maxRetries={}, includeUnsettledPaidBills={}",
				fromTime, toTime, limit, criteria.getMaxRetries(), includeUnsettledPaidBills);

		List<String> unsettledPaidPaymentIds = Collections.emptyList();
		if (includeUnsettledPaidBills) {
			List<String> unsettledPaidBillIds = billingServiceRepository.fetchUnsettledPaidBillIds(
					requestInfo, limit, fromTime, toTime,
					criteria.getTenantId(), criteria.getBusinessService());
			unsettledPaidPaymentIds = paymentRepository.fetchPaymentIdsByBillIds(
					unsettledPaidBillIds, criteria.getTenantId(), criteria.getBusinessService());
		}
		List<String> failedBackUpdateIds = billingServiceRepository.fetchFailedBackUpdatePaymentIds(
				requestInfo, limit * 2, criteria.getMaxRetries(), criteria.getFromTime(), criteria.getToTime());
		List<String> recentCandidateIds = paymentRepository.fetchCandidatePaymentIdsForAutoResettle(
				fromTime, toTime, criteria.getTenantId(), criteria.getBusinessService(), limit);
		Set<String> recentlySkippedNoDemandIds = paymentRepository.fetchRecentlySkippedNoDemandPaymentIds(
				System.currentTimeMillis() - (24L * 3600L * 1000L));

		List<String> candidateIds = mergeCandidateIds(
				unsettledPaidPaymentIds, failedBackUpdateIds, recentCandidateIds,
				recentlySkippedNoDemandIds, limit);
		log.info("Auto-resettle candidate sources: unsettledPaidIds={}, failedBackUpdateIds={}, recentCandidateIds={}, skippedNoDemandIds={}, mergedCandidateIds={}",
				unsettledPaidPaymentIds, failedBackUpdateIds, recentCandidateIds,
				recentlySkippedNoDemandIds, candidateIds);

		int totalFound = (candidateIds != null) ? candidateIds.size() : 0;
		int resettled = 0;
		int skipped = 0;
		int failed = 0;
		List<String> resettledIds = new ArrayList<>();
		List<String> resettledReceiptNumbers = new ArrayList<>();
		List<String> failedIds = new ArrayList<>();
		List<String> messages = new ArrayList<>();

		String batchId = UUID.randomUUID().toString();
		String userUuid = (requestInfo != null && requestInfo.getUserInfo() != null)
				? requestInfo.getUserInfo().getUuid()
				: "CRON_SYSTEM";
		List<PaymentResettleDetailAudit> detailAudits = new ArrayList<>();

		if (totalFound > 0) {
			long tFetch = System.currentTimeMillis();
			List<Payment> payments = paymentRepository.fetchPaymentsByIds(candidateIds, criteria.getTenantId());
			log.info("Auto-resettle fetched {} payments in {} ms",
					payments != null ? payments.size() : 0, System.currentTimeMillis() - tFetch);

			long tBills = System.currentTimeMillis();
			Map<String, Bill> prefetchedBills = prefetchBillsForPayments(requestInfo, payments);
			log.info("Auto-resettle prefetchBills returned {} bills in {} ms",
					prefetchedBills.size(), System.currentTimeMillis() - tBills);

			long tDemands = System.currentTimeMillis();
			Map<String, DemandDTO> prefetchedDemands = prefetchDemandsForPayments(requestInfo, payments);
			log.info("Auto-resettle prefetchDemands returned {} demands in {} ms",
					prefetchedDemands.size(), System.currentTimeMillis() - tDemands);

			long tLoop = System.currentTimeMillis();

			for (Payment payment : payments) {
				String paymentId = payment.getId();
				String receiptNumber = null;
				String originalBillId = null;
				String consumerCode = null;
				String businessService = null;
				try {
					if (payment.getPaymentStatus() != null
							&& ("CANCELLED".equalsIgnoreCase(payment.getPaymentStatus().toString())
									|| "DISHONOURED".equalsIgnoreCase(payment.getPaymentStatus().toString()))) {
						skipped++;
						continue;
					}

					if (!StringUtils.isEmpty(criteria.getBusinessService())
							&& !CollectionUtils.isEmpty(payment.getPaymentDetails())) {
						String primaryBs = payment.getPaymentDetails().get(0).getBusinessService();
						if (!criteria.getBusinessService().equalsIgnoreCase(primaryBs)) {
							skipped++;
							continue;
						}
					}

					if (!CollectionUtils.isEmpty(payment.getPaymentDetails())) {
						PaymentDetail primary = payment.getPaymentDetails().get(0);
						originalBillId = primary.getBillId();
						receiptNumber = primary.getReceiptNumber();
						businessService = primary.getBusinessService();
						if (primary.getBill() != null) {
							consumerCode = primary.getBill().getConsumerCode();
						}
					}

					RequestInfo enrichedRequestInfo = enrichRequestInfoWithSystemRoles(requestInfo, payment.getTenantId());
					SettlementEvaluation evaluation = evaluateSettlement(
							enrichedRequestInfo, payment, prefetchedBills, prefetchedDemands);

					if (evaluation.state == SettlementState.NO_ACTIVE_DEMANDS
							|| evaluation.state == SettlementState.ALREADY_SETTLED) {
						skipped++;
						detailAudits.add(PaymentResettleDetailAudit.builder()
								.id(UUID.randomUUID().toString())
								.batchId(batchId)
								.paymentId(paymentId)
								.receiptNumber(receiptNumber)
								.consumerCode(consumerCode)
								.businessService(businessService)
								.billId(originalBillId)
								.tenantId(payment.getTenantId())
								.resettleStatus("SKIPPED")
								.failureReason(evaluation.reason)
								.createdTime(System.currentTimeMillis())
								.createdBy(userUuid)
								.build());
						continue;
					}

					// Resettle payment ONLY after confirming active settleable demands exist
					// 1. Cancel phantom active bill & reactivate original bill only if original bill is not already PAID
					String cancelledActiveBillId = null;
					if (evaluation.anyBillNotPaid) {
						cancelledActiveBillId = cancelPhantomActiveBillIfPresent(enrichedRequestInfo,
								payment.getTenantId(), consumerCode, businessService, originalBillId);

						if (!StringUtils.isEmpty(originalBillId)) {
							try {
								billingServiceRepository.reactivateBill(enrichedRequestInfo, originalBillId);
							} catch (Exception e) {
								log.warn("Auto-resettle: error reactivating bill {}: {}", originalBillId, e.getMessage());
							}
						}
					}

					// 2. Produce to Kafka with verified reconciliation marker
					PaymentRequest paymentRequest = new PaymentRequest(enrichedRequestInfo, withReconcileFlag(payment));
					String key = payment.getMobileNumber() + payment.getId();
					producer.producer(applicationProperties.getCreatePaymentTopicName(), key, paymentRequest);

					resettled++;
					resettledIds.add(paymentId);
					if (receiptNumber != null) {
						resettledReceiptNumbers.add(receiptNumber);
					}
					String msg = "Successfully resettled payment " + paymentId
							+ (receiptNumber != null ? " (receiptNumber: " + receiptNumber + ", originalBillId: " : " (originalBillId: ")
							+ originalBillId
							+ (cancelledActiveBillId != null ? ", cancelledActiveBillId: " + cancelledActiveBillId : "")
							+ ", state: " + evaluation.state + " - " + evaluation.reason
							+ ")";
					messages.add(msg);
					log.info(msg);

					detailAudits.add(PaymentResettleDetailAudit.builder()
							.id(UUID.randomUUID().toString())
							.batchId(batchId)
							.paymentId(paymentId)
							.receiptNumber(receiptNumber)
							.consumerCode(consumerCode)
							.businessService(businessService)
							.billId(originalBillId)
							.tenantId(payment.getTenantId())
							.resettleStatus("SETTLED")
							.failureReason(msg)
							.createdTime(System.currentTimeMillis())
							.createdBy(userUuid)
							.build());

				} catch (Exception e) {
					log.error("Failed to auto-resettle payment " + paymentId, e);
					failed++;
					failedIds.add(paymentId);
					String errorMsg = "Failed to resettle payment " + paymentId + ": " + e.getMessage();
					messages.add(errorMsg);

					detailAudits.add(PaymentResettleDetailAudit.builder()
							.id(UUID.randomUUID().toString())
							.batchId(batchId)
							.paymentId(paymentId)
							.receiptNumber(receiptNumber)
							.consumerCode(consumerCode)
							.businessService(businessService)
							.billId(originalBillId)
							.tenantId(payment.getTenantId())
							.resettleStatus("FAILED")
							.failureReason(e.getMessage() != null ? e.getMessage() : e.toString())
							.createdTime(System.currentTimeMillis())
							.createdBy(userUuid)
							.build());
				}
			}
			log.info("Auto-resettle loop finished in {} ms (resettled={}, skipped={}, failed={})",
					System.currentTimeMillis() - tLoop, resettled, skipped, failed);
		}

		// Save batch audit summary and detail audits
		PaymentResettleBatchAudit batchAudit = PaymentResettleBatchAudit.builder()
				.id(UUID.randomUUID().toString())
				.batchId(batchId)
				.tenantId(criteria.getTenantId())
				.businessService(criteria.getBusinessService())
				.fromTime(fromTime)
				.toTime(toTime)
				.totalFound(totalFound)
				.totalSettled(resettled)
				.totalSkipped(skipped)
				.totalFailed(failed)
				.status(failed == 0 ? "COMPLETED" : (resettled > 0 ? "PARTIAL" : "FAILED"))
				.createdTime(System.currentTimeMillis())
				.createdBy(userUuid)
				.build();

		paymentRepository.saveResettleBatchAudit(batchAudit);
		paymentRepository.saveResettleDetailAudit(detailAudits);

		ResponseInfo responseInfo = ResponseInfoFactory.createResponseInfoFromRequestInfo(requestInfo, true);
		return PaymentAutoResettleResponse.builder()
				.responseInfo(responseInfo)
				.batchId(batchId)
				.totalFound(totalFound)
				.resettled(resettled)
				.skipped(skipped)
				.failed(failed)
				.resettledPaymentIds(resettledIds)
				.resettledReceiptNumbers(resettledReceiptNumbers)
				.failedPaymentIds(failedIds)
				.messages(messages)
				.build();
	}

	public List<PaymentResettleBatchAudit> getResettleBatchAudits(String tenantId, Integer limit) {
		return paymentRepository.fetchResettleBatchAudits(tenantId, limit);
	}

	public List<PaymentResettleDetailAudit> getResettleDetailAudits(String batchId, String paymentId, String status, Integer limit) {
		return paymentRepository.fetchResettleDetailAudits(batchId, paymentId, status, limit);
	}

	public PaymentReplayResponse replayPayment(PaymentReplayRequest replayRequest) {
		if (replayRequest == null || replayRequest.getReplayCriteria() == null) {
			throw new CustomException("INVALID_REQUEST", "Replay criteria cannot be null");
		}

		PaymentReplayCriteria criteria = replayRequest.getReplayCriteria();
		if (StringUtils.isEmpty(criteria.getTenantId())) {
			throw new CustomException("INVALID_TENANT", "TenantId is mandatory for replaying payments");
		}

		if (StringUtils.isEmpty(criteria.getPaymentId()) && StringUtils.isEmpty(criteria.getReceiptNumber())
				&& StringUtils.isEmpty(criteria.getConsumerCode()) && StringUtils.isEmpty(criteria.getBillId())) {
			throw new CustomException("INVALID_CRITERIA",
					"At least one of paymentId, receiptNumber, consumerCode, or billId must be provided");
		}

		PaymentSearchCriteria searchCriteria = PaymentSearchCriteria.builder()
				.tenantId(criteria.getTenantId())
				.offset(0)
				.limit(applicationProperties.getReceiptsSearchDefaultLimit())
				.build();

		if (!StringUtils.isEmpty(criteria.getPaymentId())) {
			Set<String> ids = new HashSet<>();
			ids.add(criteria.getPaymentId());
			searchCriteria.setIds(ids);
		}
		if (!StringUtils.isEmpty(criteria.getReceiptNumber())) {
			Set<String> receiptNumbers = new HashSet<>();
			receiptNumbers.add(criteria.getReceiptNumber());
			searchCriteria.setReceiptNumbers(receiptNumbers);
		}
		if (!StringUtils.isEmpty(criteria.getConsumerCode())) {
			Set<String> consumerCodes = new HashSet<>();
			consumerCodes.add(criteria.getConsumerCode());
			searchCriteria.setConsumerCodes(consumerCodes);
		}
		if (!StringUtils.isEmpty(criteria.getBillId())) {
			Set<String> billIds = new HashSet<>();
			billIds.add(criteria.getBillId());
			searchCriteria.setBillIds(billIds);
		}
		if (!StringUtils.isEmpty(criteria.getBusinessService())) {
			searchCriteria.setBusinessService(criteria.getBusinessService());
		}

		List<Payment> payments = paymentRepository.fetchPayments(searchCriteria);
		if (CollectionUtils.isEmpty(payments)) {
			throw new CustomException("PAYMENT_NOT_FOUND", "No payment found matching given replay criteria");
		}

		RequestInfo enrichedRequestInfo = enrichRequestInfoWithSystemRoles(replayRequest.getRequestInfo(), criteria.getTenantId());
		List<Payment> replayedPayments = new ArrayList<>();
		String topic = applicationProperties.getCreatePaymentTopicName();

		for (Payment payment : payments) {
			if (!CollectionUtils.isEmpty(payment.getPaymentDetails())) {
				for (PaymentDetail detail : payment.getPaymentDetails()) {
					if (detail.getBill() == null) {
						detail.setBill(Bill.builder()
								.id(detail.getBillId())
								.tenantId(payment.getTenantId())
								.consumerCode(criteria.getConsumerCode())
								.businessService(detail.getBusinessService())
								.build());
					} else {
						if (StringUtils.isEmpty(detail.getBill().getConsumerCode()) && !StringUtils.isEmpty(criteria.getConsumerCode())) {
							detail.getBill().setConsumerCode(criteria.getConsumerCode());
						}
						if (StringUtils.isEmpty(detail.getBill().getBusinessService()) && !StringUtils.isEmpty(detail.getBusinessService())) {
							detail.getBill().setBusinessService(detail.getBusinessService());
						}
					}
				}
			}

			PaymentRequest paymentRequest = new PaymentRequest(enrichedRequestInfo, payment);
			String key = payment.getMobileNumber() + payment.getId();
			producer.producer(topic, key, paymentRequest);
			log.info("Payment event successfully replayed to Kafka topic {} for payment ID {} (consumerCode: {})",
					topic, payment.getId(), criteria.getConsumerCode());
			replayedPayments.add(payment);
		}

		try {
			String userUuid = (replayRequest.getRequestInfo() != null && replayRequest.getRequestInfo().getUserInfo() != null)
					? replayRequest.getRequestInfo().getUserInfo().getUuid()
					: "SYSTEM";
			for (Payment payment : replayedPayments) {
				String cCode = criteria.getConsumerCode();
				if (StringUtils.isEmpty(cCode) && !CollectionUtils.isEmpty(payment.getPaymentDetails()) && payment.getPaymentDetails().get(0).getBill() != null) {
					cCode = payment.getPaymentDetails().get(0).getBill().getConsumerCode();
				}
				String bService = !CollectionUtils.isEmpty(payment.getPaymentDetails())
						? payment.getPaymentDetails().get(0).getBusinessService()
						: criteria.getBusinessService();
				String billId = !CollectionUtils.isEmpty(payment.getPaymentDetails())
						? payment.getPaymentDetails().get(0).getBillId()
						: criteria.getBillId();

				PaymentResettleDetailAudit detailAudit = PaymentResettleDetailAudit.builder()
						.id(UUID.randomUUID().toString())
						.batchId("REPLAY-" + UUID.randomUUID().toString().substring(0, 8))
						.paymentId(payment.getId())
						.consumerCode(cCode)
						.businessService(bService)
						.billId(billId)
						.tenantId(payment.getTenantId())
						.resettleStatus("REPLAYED")
						.failureReason("Payment event replayed to Kafka topic: " + topic)
						.createdTime(System.currentTimeMillis())
						.createdBy(userUuid)
						.build();
				paymentRepository.saveResettleDetailAudit(Collections.singletonList(detailAudit));
			}
		} catch (Exception e) {
			log.warn("Failed to save replay audit record: {}", e.getMessage());
		}

		ResponseInfo responseInfo = ResponseInfoFactory.createResponseInfoFromRequestInfo(replayRequest.getRequestInfo(), true);
		return PaymentReplayResponse.builder()
				.responseInfo(responseInfo)
				.status("SUCCESS")
				.message("Payment event successfully replayed to Kafka topic " + topic + " for " + replayedPayments.size() + " payment(s).")
				.payments(replayedPayments)
				.totalReplayed(replayedPayments.size())
				.topic(topic)
				.consumerCode(criteria.getConsumerCode())
				.tenantId(criteria.getTenantId())
				.build();
	}

	private enum SettlementState {
		NO_ACTIVE_DEMANDS,
		NEEDS_DEMAND_SETTLEMENT,
		NEEDS_BILL_STATUS_SYNC_ONLY,
		ALREADY_SETTLED
	}

	private static class SettlementEvaluation {
		final SettlementState state;
		final boolean anyBillNotPaid;
		final String reason;

		SettlementEvaluation(SettlementState state, boolean anyBillNotPaid, String reason) {
			this.state = state;
			this.anyBillNotPaid = anyBillNotPaid;
			this.reason = reason;
		}
	}

	private List<String> mergeCandidateIds(List<String> unsettledPaidPaymentIds, List<String> failedBackUpdateIds,
			List<String> recentCandidateIds, Set<String> excludeIds, int limit) {
		Set<String> merged = new LinkedHashSet<>();
		List<List<String>> sources = new ArrayList<>();
		sources.add(unsettledPaidPaymentIds != null ? unsettledPaidPaymentIds : Collections.emptyList());
		sources.add(failedBackUpdateIds != null ? failedBackUpdateIds : Collections.emptyList());
		sources.add(recentCandidateIds != null ? recentCandidateIds : Collections.emptyList());

		int index = 0;
		boolean addedAny;
		do {
			addedAny = false;
			for (List<String> src : sources) {
				if (index < src.size()) {
					addedAny = true;
					String id = src.get(index);
					if (id != null && (excludeIds == null || !excludeIds.contains(id))) {
						merged.add(id);
						if (merged.size() >= limit) {
							return new ArrayList<>(merged);
						}
					}
				}
			}
			index++;
		} while (addedAny && merged.size() < limit);

		return new ArrayList<>(merged);
	}

	private Map<String, Bill> prefetchBillsForPayments(RequestInfo requestInfo, List<Payment> payments) {
		Map<String, Bill> billMap = new HashMap<>();
		if (CollectionUtils.isEmpty(payments)) {
			return billMap;
		}
		// Group billIds by tenantId and separate duplicate consumerCodes across chunks because
		// billing-service _search collapses multiple bills for the same consumerCode into min(createddate).
		Map<String, List<Map.Entry<String, String>>> byTenant = new HashMap<>();
		Set<String> seenBillIds = new HashSet<>();
		for (Payment p : payments) {
			if (p.getTenantId() == null || CollectionUtils.isEmpty(p.getPaymentDetails())) {
				continue;
			}
			for (PaymentDetail pd : p.getPaymentDetails()) {
				if (StringUtils.isEmpty(pd.getBillId()) || !seenBillIds.add(pd.getBillId())) {
					continue;
				}
				String cc = (pd.getBill() != null && !StringUtils.isEmpty(pd.getBill().getConsumerCode()))
						? pd.getBill().getConsumerCode() : pd.getBillId();
				byTenant.computeIfAbsent(p.getTenantId(), k -> new ArrayList<>())
						.add(new java.util.AbstractMap.SimpleEntry<>(pd.getBillId(), cc));
			}
		}
		for (Map.Entry<String, List<Map.Entry<String, String>>> entry : byTenant.entrySet()) {
			String tenantId = entry.getKey();
			RequestInfo reqInfo = enrichRequestInfoWithSystemRoles(requestInfo, tenantId);
			List<Map.Entry<String, String>> pending = new ArrayList<>(entry.getValue());
			while (!pending.isEmpty()) {
				List<String> chunkIds = new ArrayList<>();
				Set<String> chunkConsumerCodes = new HashSet<>();
				List<Map.Entry<String, String>> nextRound = new ArrayList<>();
				for (Map.Entry<String, String> item : pending) {
					if (chunkIds.size() < 50 && chunkConsumerCodes.add(item.getValue())) {
						chunkIds.add(item.getKey());
					} else {
						nextRound.add(item);
					}
				}
				if (!chunkIds.isEmpty()) {
					try {
						List<Bill> fetched = billingServiceRepository.fetchBill(reqInfo, tenantId, chunkIds);
						if (!CollectionUtils.isEmpty(fetched)) {
							for (Bill b : fetched) {
								if (b.getId() != null) {
									billMap.put(b.getId(), b);
								}
							}
						}
					} catch (Exception e) {
						log.warn("Batch fetchBill failed for tenant {} chunk size {}: {}",
								tenantId, chunkIds.size(), e.getMessage());
					}
				}
				pending = nextRound;
			}
		}
		return billMap;
	}

	private Map<String, DemandDTO> prefetchDemandsForPayments(RequestInfo requestInfo, List<Payment> payments) {
		Map<String, DemandDTO> demandMap = new HashMap<>();
		if (CollectionUtils.isEmpty(payments)) {
			return demandMap;
		}
		Map<String, Set<String>> byTenant = new HashMap<>();
		for (Payment p : payments) {
			if (p.getTenantId() == null || CollectionUtils.isEmpty(p.getPaymentDetails())) {
				continue;
			}
			for (PaymentDetail pd : p.getPaymentDetails()) {
				if (pd.getBill() != null && !CollectionUtils.isEmpty(pd.getBill().getBillDetails())) {
					for (BillDetail bd : pd.getBill().getBillDetails()) {
						if (!StringUtils.isEmpty(bd.getDemandId())) {
							byTenant.computeIfAbsent(p.getTenantId(), k -> new LinkedHashSet<>()).add(bd.getDemandId());
						}
					}
				}
			}
		}
		for (Map.Entry<String, Set<String>> entry : byTenant.entrySet()) {
			String tenantId = entry.getKey();
			RequestInfo reqInfo = enrichRequestInfoWithSystemRoles(requestInfo, tenantId);
			try {
				List<DemandDTO> fetched = billingServiceRepository.fetchDemandsByIds(reqInfo, tenantId, entry.getValue());
				if (!CollectionUtils.isEmpty(fetched)) {
					for (DemandDTO d : fetched) {
						if (d.getId() != null) {
							demandMap.put(d.getId(), d);
						}
					}
				}
			} catch (Exception e) {
				log.warn("Batch fetchDemandsByIds failed for tenant {}: {}", tenantId, e.getMessage());
			}
		}
		return demandMap;
	}

	private SettlementEvaluation evaluateSettlement(RequestInfo requestInfo, Payment payment) {
		return evaluateSettlement(requestInfo, payment, null, null);
	}

	private SettlementEvaluation evaluateSettlement(RequestInfo requestInfo, Payment payment,
			Map<String, Bill> prefetchedBills, Map<String, DemandDTO> prefetchedDemands) {
		if (CollectionUtils.isEmpty(payment.getPaymentDetails())) {
			return new SettlementEvaluation(SettlementState.NO_ACTIVE_DEMANDS, false,
					"NO_ACTIVE_DEMANDS: Payment has no paymentDetails");
		}

		Set<String> billIds = new LinkedHashSet<>();
		Set<String> demandIds = new LinkedHashSet<>();
		List<Bill> paymentBills = new ArrayList<>();

		for (PaymentDetail detail : payment.getPaymentDetails()) {
			if (!StringUtils.isEmpty(detail.getBillId())) {
				billIds.add(detail.getBillId());
			}
			if (detail.getBill() != null) {
				paymentBills.add(detail.getBill());
				if (!CollectionUtils.isEmpty(detail.getBill().getBillDetails())) {
					for (BillDetail bd : detail.getBill().getBillDetails()) {
						if (!StringUtils.isEmpty(bd.getDemandId())) {
							demandIds.add(bd.getDemandId());
						}
					}
				}
			}
		}

		List<Bill> billingBills = Collections.emptyList();
		boolean canHaveConsumerCodeCollision = false;
		for (Bill pb : paymentBills) {
			if (StringUtils.isEmpty(pb.getConsumerCode())) {
				canHaveConsumerCodeCollision = true;
				break;
			}
		}
		if (paymentBills.isEmpty()) {
			canHaveConsumerCodeCollision = true;
		}
		if (!CollectionUtils.isEmpty(billIds)) {
			if (prefetchedBills != null) {
				List<Bill> matched = new ArrayList<>();
				List<String> missingBillIds = new ArrayList<>();
				for (String bid : billIds) {
					Bill b = prefetchedBills.get(bid);
					if (b != null) {
						matched.add(b);
					} else if (canHaveConsumerCodeCollision) {
						missingBillIds.add(bid);
					}
				}
				if (!missingBillIds.isEmpty()) {
					List<Bill> fallbackBills = billingServiceRepository.fetchBill(
							requestInfo, payment.getTenantId(), missingBillIds);
					if (!CollectionUtils.isEmpty(fallbackBills)) {
						matched.addAll(fallbackBills);
					}
				}
				billingBills = matched;
			} else {
				billingBills = billingServiceRepository.fetchBill(requestInfo, payment.getTenantId(),
						new ArrayList<>(billIds));
			}
		}

		boolean demandIdsCameFromBillingBills = CollectionUtils.isEmpty(demandIds);
		if (demandIdsCameFromBillingBills && !CollectionUtils.isEmpty(billingBills)) {
			for (Bill bill : billingBills) {
				if (!CollectionUtils.isEmpty(bill.getBillDetails())) {
					for (BillDetail bd : bill.getBillDetails()) {
						if (!StringUtils.isEmpty(bd.getDemandId())) {
							demandIds.add(bd.getDemandId());
						}
					}
				}
			}
		}

		boolean anyBillNotPaid = CollectionUtils.isEmpty(billingBills);
		if (!CollectionUtils.isEmpty(billingBills)) {
			for (Bill bill : billingBills) {
				if (bill.getStatus() == null || !"PAID".equalsIgnoreCase(bill.getStatus().toString())) {
					anyBillNotPaid = true;
					break;
				}
			}
		}

		if (CollectionUtils.isEmpty(demandIds)) {
			return new SettlementEvaluation(SettlementState.NO_ACTIVE_DEMANDS, anyBillNotPaid,
					"NO_ACTIVE_DEMANDS: No demandIds linked to payment");
		}

		List<DemandDTO> activeDemands;
		if (prefetchedDemands != null) {
			activeDemands = new ArrayList<>();
			Set<String> missingDemandIds = new LinkedHashSet<>();
			for (String did : demandIds) {
				DemandDTO d = prefetchedDemands.get(did);
				if (d != null) {
					activeDemands.add(d);
				} else if (demandIdsCameFromBillingBills) {
					missingDemandIds.add(did);
				}
			}
			if (!missingDemandIds.isEmpty()) {
				List<DemandDTO> fallbackDemands = billingServiceRepository.fetchDemandsByIds(
						requestInfo, payment.getTenantId(), missingDemandIds);
				if (!CollectionUtils.isEmpty(fallbackDemands)) {
					activeDemands.addAll(fallbackDemands);
				}
			}
		} else {
			activeDemands = billingServiceRepository.fetchDemandsByIds(
					requestInfo, payment.getTenantId(), demandIds);
		}
		if (CollectionUtils.isEmpty(activeDemands)) {
			return new SettlementEvaluation(SettlementState.NO_ACTIVE_DEMANDS, anyBillNotPaid,
					"NO_ACTIVE_DEMANDS: Linked demands are cancelled, inactive, or missing demand details");
		}

		Map<String, DemandDTO> activeDemandMap = new HashMap<>();
		for (DemandDTO demand : activeDemands) {
			if (demand.getId() != null && "ACTIVE".equalsIgnoreCase(demand.getStatus())
					&& !CollectionUtils.isEmpty(demand.getDemandDetails())) {
				activeDemandMap.put(demand.getId(), demand);
			}
		}
		if (activeDemandMap.isEmpty()) {
			return new SettlementEvaluation(SettlementState.NO_ACTIVE_DEMANDS, anyBillNotPaid,
					"NO_ACTIVE_DEMANDS: No ACTIVE demands with demand details found in billing-service");
		}

		boolean needsDemandSettlement = hasUnsettledActiveDemand(paymentBills, activeDemandMap);
		if (!needsDemandSettlement && !CollectionUtils.isEmpty(billingBills) && paymentBills.isEmpty()) {
			needsDemandSettlement = hasUnsettledActiveDemand(billingBills, activeDemandMap);
		}

		if (needsDemandSettlement) {
			return new SettlementEvaluation(SettlementState.NEEDS_DEMAND_SETTLEMENT, anyBillNotPaid,
					anyBillNotPaid ? "Bill not PAID and active demand has unsettled balance"
							: "Bill is PAID but active demand collectionAmount is unsettled");
		}

		if (anyBillNotPaid) {
			return new SettlementEvaluation(SettlementState.NEEDS_BILL_STATUS_SYNC_ONLY, true,
					"Active demands already settled; bill status needs sync to PAID");
		}

		return new SettlementEvaluation(SettlementState.ALREADY_SETTLED, false,
				"Bill already settled/PAID and active demands settled in billing-service");
	}

	private boolean hasUnsettledActiveDemand(List<Bill> bills, Map<String, DemandDTO> activeDemandMap) {
		if (CollectionUtils.isEmpty(bills)) {
			return false;
		}
		for (Bill bill : bills) {
			if (CollectionUtils.isEmpty(bill.getBillDetails())) {
				continue;
			}
			for (BillDetail bd : bill.getBillDetails()) {
				if (bd.getAmount() != null && bd.getAmount().compareTo(BigDecimal.ZERO) != 0
						&& (bd.getAmountPaid() == null || bd.getAmountPaid().compareTo(BigDecimal.ZERO) == 0)) {
					continue;
				}
				DemandDTO demand = activeDemandMap.get(bd.getDemandId());
				if (demand == null || Boolean.TRUE.equals(demand.getIsPaymentCompleted())) {
					continue;
				}
				if (CollectionUtils.isEmpty(bd.getBillAccountDetails())) {
					continue;
				}

				Map<String, List<DemandDetailDTO>> byTaxHead = new HashMap<>();
				for (DemandDetailDTO dd : demand.getDemandDetails()) {
					if (dd.getTaxHeadMasterCode() != null) {
						byTaxHead.computeIfAbsent(dd.getTaxHeadMasterCode(), k -> new ArrayList<>()).add(dd);
					}
				}

				for (BillAccountDetail bad : bd.getBillAccountDetails()) {
					String taxHead = bad.getTaxHeadCode();
					BigDecimal adjusted = bad.getAdjustedAmount();
					if (taxHead == null || adjusted == null || adjusted.compareTo(BigDecimal.ZERO) <= 0) {
						continue;
					}
					if (taxHead.toUpperCase().contains("ADVANCE")) {
						continue;
					}
					List<DemandDetailDTO> matching = byTaxHead.get(taxHead);
					if (CollectionUtils.isEmpty(matching)) {
						continue;
					}
					BigDecimal totalTax = BigDecimal.ZERO;
					BigDecimal totalCollected = BigDecimal.ZERO;
					for (DemandDetailDTO dd : matching) {
						if (dd.getTaxAmount() != null && dd.getTaxAmount().compareTo(BigDecimal.ZERO) > 0) {
							totalTax = totalTax.add(dd.getTaxAmount());
							if (dd.getCollectionAmount() != null) {
								totalCollected = totalCollected.add(dd.getCollectionAmount());
							}
						}
					}
					BigDecimal remainingCapacity = totalTax.subtract(totalCollected);
					if (remainingCapacity.compareTo(BigDecimal.ZERO) > 0
							&& totalCollected.compareTo(adjusted) < 0) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private String cancelPhantomActiveBillIfPresent(RequestInfo requestInfo, String tenantId, String consumerCode,
			String businessService, String originalBillId) {
		if (StringUtils.isEmpty(consumerCode) || StringUtils.isEmpty(businessService)) {
			return null;
		}
		try {
			List<Bill> activeBills = billingServiceRepository.searchBills(
					requestInfo, tenantId, consumerCode, businessService, "ACTIVE");
			if (!CollectionUtils.isEmpty(activeBills)) {
				for (Bill activeBill : activeBills) {
					if (activeBill.getId() != null && !activeBill.getId().equals(originalBillId)) {
						log.info("Auto-resettle: cancelling phantom active bill {} for consumerCode {}",
								activeBill.getId(), consumerCode);
						billingServiceRepository.cancelBill(requestInfo, tenantId, consumerCode, businessService);
						return activeBill.getId();
					}
				}
			}
		} catch (Exception e) {
			log.warn("Error inspecting/cancelling phantom active bill for consumerCode {}: {}",
					consumerCode, e.getMessage());
		}
		return null;
	}

	private Payment withReconcileFlag(Payment payment) {
		ObjectNode details = (payment.getAdditionalDetails() != null && payment.getAdditionalDetails().isObject())
				? ((ObjectNode) payment.getAdditionalDetails()).deepCopy()
				: JsonNodeFactory.instance.objectNode();
		details.put("reconcileIfUnsettled", true);
		payment.setAdditionalDetails(details);
		return payment;
	}

	private RequestInfo enrichRequestInfoWithSystemRoles(RequestInfo requestInfo, String tenantId) {
		if (requestInfo == null) {
			requestInfo = new RequestInfo();
		}
		User userInfo = requestInfo.getUserInfo();
		if (userInfo == null) {
			userInfo = User.builder()
					.id(1L)
					.userName("SYSTEM")
					.name("System User")
					.type("SYSTEM")
					.roles(new ArrayList<>())
					.build();
			requestInfo.setUserInfo(userInfo);
		}
		List<Role> roles = userInfo.getRoles();
		if (roles == null) {
			roles = new ArrayList<>();
			userInfo.setRoles(roles);
		}
		boolean hasSystemPayment = false;
		for (Role role : roles) {
			if (role != null && "SYSTEM_PAYMENT".equalsIgnoreCase(role.getCode())) {
				hasSystemPayment = true;
				break;
			}
		}
		if (!hasSystemPayment) {
			roles.add(Role.builder()
					.code("SYSTEM_PAYMENT")
					.name("System Payment")
					.build());
		}
		boolean hasAnonymous = false;
		for (Role role : roles) {
			if (role != null && "ANONYMOUS".equalsIgnoreCase(role.getCode())) {
				hasAnonymous = true;
				break;
			}
		}
		if (!hasAnonymous) {
			roles.add(Role.builder()
					.code("ANONYMOUS")
					.name("Anonymous")
					.build());
		}
		return requestInfo;
	}

}
