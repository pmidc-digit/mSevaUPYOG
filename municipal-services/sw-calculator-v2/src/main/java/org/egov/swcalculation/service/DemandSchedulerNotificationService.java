package org.egov.swcalculation.service;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.swcalculation.config.SWCalculationConfiguration;
import org.egov.swcalculation.constants.SWCalculationConstant;
import org.egov.swcalculation.producer.SWCalculationProducer;
import org.egov.swcalculation.util.SWCalculationUtil;
import org.egov.swcalculation.web.models.*;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class DemandSchedulerNotificationService {

	@Autowired
	private SWCalculationConfiguration configs;

	@Autowired
	private SWCalculationProducer swCalculationProducer;

	@Autowired
	private SWCalculationUtil utils;

	@Autowired
	private NamedParameterJdbcTemplate jdbcTemplate;

	private static final DecimalFormat CURRENCY_FORMAT = new DecimalFormat("#,##,##0.00");
	private static final DecimalFormat COUNT_FORMAT = new DecimalFormat("#,##,###");
	private final ConcurrentHashMap<String, ConcurrentHashMap<String, String>> recentBatchFailures = new ConcurrentHashMap<>();

	private Set<String> getToRecipients() {
		String recipients = configs.getMailRecipients();
		if (StringUtils.isBlank(recipients)) {
			recipients = "msevasupport@gmail.com";
		}
		return Arrays.stream(recipients.split(","))
				.map(String::trim)
				.filter(StringUtils::isNotBlank)
				.collect(Collectors.toSet());
	}

	private Set<String> getCcRecipients() {
		String ccRecipients = configs.getMailCcRecipients();
		if (StringUtils.isBlank(ccRecipients)) {
			return Collections.emptySet();
		}
		return Arrays.stream(ccRecipients.split(","))
				.map(String::trim)
				.filter(StringUtils::isNotBlank)
				.collect(Collectors.toSet());
	}

	private String getCityName(String tenantId) {
		if (StringUtils.isBlank(tenantId)) {
			return "Unknown";
		}
		String city = tenantId.contains(".")
				? tenantId.substring(tenantId.indexOf('.') + 1)
				: tenantId;
		if (city.isEmpty()) {
			return tenantId;
		}
		return city.substring(0, 1).toUpperCase() + city.substring(1).toLowerCase();
	}

	/**
	 * Sends a single consolidated email containing all tenants and connection counts on scheduler hit.
	 * Template fetched strictly from localization service (message table).
	 */
	public void sendConsolidatedStartEmail(List<TenantDemandSummary> summaries, RequestInfo requestInfo) {
		if (configs.getIsMailEnabled() == null || !configs.getIsMailEnabled()) {
			log.info("Email notifications are disabled. Skipping sewerage start email.");
			return;
		}

		if (summaries == null || summaries.isEmpty()) {
			log.info("No tenant summaries provided for consolidated sewerage start email.");
			return;
		}

		String primaryTenant = summaries.get(0).getTenantId();
		String localizationMessage = "";
		try {
			localizationMessage = utils.getLocalizationMessages(primaryTenant, requestInfo);
		} catch (Exception e) {
			log.warn("Failed to fetch localization messages for sewerage start email (tenant: {}): {}", primaryTenant, e.getMessage());
		}

		String template = utils.getMessageTemplate(SWCalculationConstant.SW_DEMAND_GEN_START_EMAIL_TEMPLATE, localizationMessage);
		if (StringUtils.isEmpty(template)) {
			log.info("Skipping consolidated sewerage start email: {} not found in localization service (modules: {},{}).",
					SWCalculationConstant.SW_DEMAND_GEN_START_EMAIL_TEMPLATE,
					SWCalculationConstant.MODULE, SWCalculationConstant.MODULE_SW);
			return;
		}

		int totalConnectionsAllTenants = summaries.stream().mapToInt(TenantDemandSummary::getConnectionCount).sum();
		int totalTenantsCount = summaries.size();
		String triggerDate = getIstDateFormat("dd-MMM-yyyy hh:mm a").format(new Date());

		StringBuilder tableRows = new StringBuilder();
		int sNo = 1;
		for (TenantDemandSummary summary : summaries) {
			String status = StringUtils.defaultIfBlank(summary.getStatus(), "Scheduled");
			String statusBadgeColor = "Scheduled".equalsIgnoreCase(status) ? "#10b981" : "#f59e0b";
			String cityDisplay = StringUtils.isNotBlank(summary.getCityName())
					? summary.getCityName() : getCityName(summary.getTenantId());
			String billingDisplay = StringUtils.defaultIfBlank(summary.getBillingCycle(), "N/A");
			tableRows.append("<tr style=\"border-bottom: 1px solid #e5e7eb;\">")
					.append("<td style=\"padding: 10px 12px; text-align: center;\">").append(sNo++).append("</td>")
					.append("<td style=\"padding: 10px 12px; font-weight: 600; color: #1f2937;\">")
					.append(StringUtils.defaultString(summary.getTenantId())).append("</td>")
					.append("<td style=\"padding: 10px 12px;\">").append(cityDisplay).append("</td>")
					.append("<td style=\"padding: 10px 12px;\">").append(billingDisplay).append("</td>")
					.append("<td style=\"padding: 10px 12px; text-align: right; font-weight: 600; color: #2563eb;\">")
					.append(COUNT_FORMAT.format(summary.getConnectionCount())).append("</td>")
					.append("<td style=\"padding: 10px 12px; text-align: center;\"><span style=\"background-color: ")
					.append(statusBadgeColor).append("20; color: ").append(statusBadgeColor)
					.append("; padding: 4px 10px; border-radius: 12px; font-size: 12px; font-weight: bold;\">")
					.append(status).append("</span></td>")
					.append("</tr>");
		}

		String customizedMsg = template
				.replace("{triggerDate}", StringUtils.defaultString(triggerDate))
				.replace("{totalTenants}", String.valueOf(totalTenantsCount))
				.replace("{totalConnections}", COUNT_FORMAT.format(totalConnectionsAllTenants))
				.replace("{tenantRows}", tableRows.toString());

		String subject;
		String body;
		if (customizedMsg.contains("<h2>") && customizedMsg.contains("</h2>")
				&& customizedMsg.indexOf("<h2>") < customizedMsg.indexOf("</h2>")) {
			subject = customizedMsg.substring(customizedMsg.indexOf("<h2>") + 4, customizedMsg.indexOf("</h2>"));
			body = customizedMsg.substring(customizedMsg.indexOf("</h2>") + 5);
		} else {
			subject = "Sewerage Demand Generation Scheduled - Summary Report (" + getIstDateFormat("dd-MMM-yyyy").format(new Date()) + ")";
			body = customizedMsg;
		}

		Set<String> tenantIds = summaries.stream()
				.map(TenantDemandSummary::getTenantId)
				.filter(StringUtils::isNotBlank)
				.collect(Collectors.toSet());
		Set<String> toRecipients = utils.getTenantEmailIds(tenantIds, requestInfo);
		if (toRecipients == null || toRecipients.isEmpty()) {
			toRecipients = getToRecipients();
		}

		Email email = Email.builder()
				.emailTo(toRecipients)
				.emailCc(getCcRecipients())
				.subject(subject)
				.body(body)
				.isHTML(true)
				.build();

		swCalculationProducer.push(configs.getEmailNotifTopic(), EmailRequest.builder().requestInfo(requestInfo).email(email).build());
		log.info("Consolidated sewerage start email pushed to Kafka topic {} (To: {}, Cc: {})",
				configs.getEmailNotifTopic(), toRecipients, getCcRecipients());
	}

	public void sendStartEmail(String tenantId, Long from, Long to, int totalCount, RequestInfo requestInfo) {
		if (configs.getIsMailEnabled() == null || !configs.getIsMailEnabled()) return;

		String formattedFrom = from != null ? getIstDateFormat("dd-MMM-yyyy").format(new Date(from)) : "N/A";
		String formattedTo = to != null ? getIstDateFormat("dd-MMM-yyyy").format(new Date(to)) : "N/A";

		TenantDemandSummary singleSummary = TenantDemandSummary.builder()
				.tenantId(tenantId)
				.cityName(getCityName(tenantId))
				.billingCycle(formattedFrom + " to " + formattedTo)
				.taxPeriodFrom(from)
				.taxPeriodTo(to)
				.connectionCount(totalCount)
				.status("Scheduled")
				.build();

		sendConsolidatedStartEmail(Collections.singletonList(singleSummary), requestInfo);
	}

	public void clearFailureTracker(String tenantId, List<String> connectionNos) {
		if (StringUtils.isBlank(tenantId) || connectionNos == null || connectionNos.isEmpty()) {
			return;
		}
		ConcurrentHashMap<String, String> tenantFailures = recentBatchFailures.get(tenantId);
		if (tenantFailures != null) {
			connectionNos.stream().filter(Objects::nonNull).forEach(tenantFailures::remove);
		}
	}

	/**
	 * Records batch-level demand calculation errors from the Kafka consumer so completion reports
	 * reflect accurate failure counts and reasons immediately without waiting for full poll timeout.
	 */
	public void recordBatchFailure(CalculationReq request, Throwable ex) {
		if (request == null || request.getCalculationCriteria() == null || request.getCalculationCriteria().isEmpty()) {
			return;
		}
		try {
			String reason = formatFailureReason(ex);
			for (CalculationCriteria criteria : request.getCalculationCriteria()) {
				if (criteria == null || StringUtils.isBlank(criteria.getTenantId()) || StringUtils.isBlank(criteria.getConnectionNo())) {
					continue;
				}
				ConcurrentHashMap<String, String> tenantMap = recentBatchFailures
						.computeIfAbsent(criteria.getTenantId(), k -> new ConcurrentHashMap<>());
				if (tenantMap.size() < 5000) {
					tenantMap.put(criteria.getConnectionNo(), reason);
				}
			}
		} catch (Exception e) {
			log.debug("Unable to record batch failure details for notification tracker: {}", e.getMessage());
		}
	}

	private String formatFailureReason(Throwable ex) {
		if (ex == null) {
			return "Calculation failed / check server logs";
		}
		String raw = null;
		if (ex instanceof CustomException) {
			CustomException ce = (CustomException) ex;
			raw = StringUtils.isNotBlank(ce.getCode()) && !ce.getCode().equals(ce.getMessage())
					? ce.getCode() + ": " + StringUtils.defaultString(ce.getMessage())
					: ce.getMessage();
		}
		if (StringUtils.isBlank(raw)) {
			raw = StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName());
		}
		String escaped = raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		return escaped.length() > 200 ? escaped.substring(0, 197) + "..." : escaped;
	}

	private long countRecordedFailures(String tenantId, Set<String> targetConnections) {
		if (StringUtils.isBlank(tenantId) || targetConnections == null || targetConnections.isEmpty()) {
			return 0L;
		}
		ConcurrentHashMap<String, String> tenantMap = recentBatchFailures.get(tenantId);
		if (tenantMap == null || tenantMap.isEmpty()) {
			return 0L;
		}
		return targetConnections.stream().filter(tenantMap::containsKey).count();
	}

	/**
	 * Sends completion email per tenant asynchronously with success, failure, and total revenue metrics.
	 * Template fetched strictly from localization service (message table).
	 */
	public void sendCompletionEmail(String tenantId, Long from, Long to, List<String> allConnectionNos, long startTime, RequestInfo requestInfo) {
		if (configs.getIsMailEnabled() == null || !configs.getIsMailEnabled()) return;

		CompletableFuture.runAsync(() -> {
			try {
				long totalCount = allConnectionNos != null ? allConnectionNos.size() : 0;
				Set<String> targetConnSet = allConnectionNos != null
						? allConnectionNos.stream().filter(Objects::nonNull).collect(Collectors.toSet())
						: Collections.emptySet();
				long successCount = 0;
				long recordedFailureCount = 0;
				BigDecimal totalAmount = BigDecimal.ZERO;

				// Poll every 10s up to (initialWaitMs + 3 min) and exit early once all connections succeed or fail.
				long initialWaitMs = Math.min(Math.max(60000L, totalCount * 500L), 5 * 60 * 1000L);
				long maxMonitorMs = initialWaitMs + 3 * 60 * 1000L;
				long pollStartTime = System.currentTimeMillis();
				long prevSuccessCount = -1;
				int unchangedCount = 0;
				log.info("Monitoring Kafka consumer up to {}s to process {} sewerage connections for tenant: {}",
						maxMonitorMs / 1000, totalCount, tenantId);

				try {
					Thread.sleep(10000L);
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					log.error("Initial wait interrupted for sewerage completion email (tenant: {})", tenantId);
					return;
				}

				while (System.currentTimeMillis() - pollStartTime < maxMonitorMs) {
					try {
						Map<String, Object> stats = getBatchStats(tenantId, from, to);
						successCount = ((Number) stats.getOrDefault("success_count", 0)).longValue();
						Object amtObj = stats.get("total_amount");
						totalAmount = amtObj != null ? new BigDecimal(amtObj.toString()) : BigDecimal.ZERO;

						// Fallback to direct demand table if batch log is empty
						if (successCount == 0 && totalCount > 0) {
							Map<String, Object> directStats = getDirectDemandStats(tenantId, from, to);
							long directSuccess = ((Number) directStats.getOrDefault("success_count", 0)).longValue();
							if (directSuccess > 0) {
								successCount = directSuccess;
								Object directAmt = directStats.get("total_amount");
								totalAmount = directAmt != null ? new BigDecimal(directAmt.toString()) : BigDecimal.ZERO;
							}
						}

						recordedFailureCount = countRecordedFailures(tenantId, targetConnSet);
						long resolvedCount = successCount + recordedFailureCount;

						if (totalCount > 0 && resolvedCount >= totalCount) {
							log.info("All {} sewerage connections resolved for tenant {} (success={}, failed={}).",
									totalCount, tenantId, successCount, recordedFailureCount);
							break;
						}

						long elapsedMs = System.currentTimeMillis() - pollStartTime;
						if (elapsedMs >= initialWaitMs && successCount > 0 && successCount == prevSuccessCount) {
							unchangedCount++;
							if (unchangedCount >= 3) {
								log.info("Sewerage demand processing stabilized for tenant {}: successCount={}, totalCount={}",
										tenantId, successCount, totalCount);
								break;
							}
						} else {
							unchangedCount = 0;
						}
						prevSuccessCount = successCount;
					} catch (Exception e) {
						log.error("Error fetching sewerage batch stats during polling: {}", e.getMessage());
					}
					try {
						Thread.sleep(10000L);
					} catch (InterruptedException ie) {
						Thread.currentThread().interrupt();
						break;
					}
				}

				recordedFailureCount = Math.max(recordedFailureCount, countRecordedFailures(tenantId, targetConnSet));
				long failureCount = Math.max(0, totalCount - successCount);
				boolean allFailed = successCount == 0 && recordedFailureCount > 0;
				boolean timedOut = successCount == 0 && recordedFailureCount == 0 && totalCount > 0;

				String localizationMessage = "";
				try {
					localizationMessage = utils.getLocalizationMessages(tenantId, requestInfo);
				} catch (Exception e) {
					log.warn("Failed to fetch localization messages for sewerage completion email (tenant: {}): {}", tenantId, e.getMessage());
				}

				String template = utils.getMessageTemplate(SWCalculationConstant.SW_DEMAND_GEN_COMPLETION_EMAIL_TEMPLATE, localizationMessage);
				if (StringUtils.isEmpty(template)) {
					log.info("Skipping sewerage completion email (tenant: {}): {} not found in localization service (modules: {},{}).",
							tenantId, SWCalculationConstant.SW_DEMAND_GEN_COMPLETION_EMAIL_TEMPLATE,
							SWCalculationConstant.MODULE, SWCalculationConstant.MODULE_SW);
					clearFailureTracker(tenantId, allConnectionNos);
					return;
				}

				String failedConnectionsRows = "";
				if (template.contains("{failedConnectionsRows}") && allConnectionNos != null) {
					failedConnectionsRows = buildFailedConnectionsRows(tenantId, from, to, allConnectionNos);
				} else {
					clearFailureTracker(tenantId, allConnectionNos);
				}

				Date fromDate = from != null ? new Date(from) : new Date(startTime);
				String billingCycle = getIstDateFormat("MMMM yyyy").format(fromDate);

				Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"));
				cal.setTime(fromDate);
				int year = cal.get(Calendar.YEAR);
				String financialYear = year + "-" + ((year + 1) % 100);

				String generatedOn = getIstDateFormat("dd-MMM-yyyy hh:mm a").format(new Date(startTime));
				String completedOn = getIstDateFormat("dd-MMM-yyyy hh:mm a").format(new Date());

				long durationMs = Math.max(0L, System.currentTimeMillis() - startTime);
				long durationMin = (durationMs / 1000) / 60;
				long durationSec = (durationMs / 1000) % 60;
				String duration = durationMin + "m " + durationSec + "s";

				String statusLabel = allFailed ? "FAILED" : (timedOut ? "TIMEOUT" : (failureCount > 0 ? "PARTIALLY COMPLETED" : "SUCCESS"));
				String statusColor = (allFailed || timedOut) ? "#ef4444" : (failureCount > 0 ? "#f59e0b" : "#10b981");
				String cityName = getCityName(tenantId);

				double successPct = totalCount > 0 ? ((double) successCount / totalCount) * 100 : 0;
				String successPercentage = String.format("%.1f", successPct);

				String formattedFrom = from != null ? getIstDateFormat("dd-MMM-yyyy").format(new Date(from)) : "N/A";
				String formattedTo = to != null ? getIstDateFormat("dd-MMM-yyyy").format(new Date(to)) : "N/A";

				String customizedMsg = template
						.replace("{tenantId}", StringUtils.defaultString(tenantId))
						.replace("{cityName}", StringUtils.defaultString(cityName))
						.replace("{billingCycle}", StringUtils.defaultString(billingCycle))
						.replace("{formattedFrom}", StringUtils.defaultString(formattedFrom))
						.replace("{formattedTo}", StringUtils.defaultString(formattedTo))
						.replace("{financialYear}", StringUtils.defaultString(financialYear))
						.replace("{generatedOn}", StringUtils.defaultString(generatedOn))
						.replace("{completedOn}", StringUtils.defaultString(completedOn))
						.replace("{duration}", StringUtils.defaultString(duration))
						.replace("{statusLabel}", StringUtils.defaultString(statusLabel))
						.replace("{statusColor}", StringUtils.defaultString(statusColor))
						.replace("{totalCount}", String.valueOf(totalCount))
						.replace("{successCount}", String.valueOf(successCount))
						.replace("{failureCount}", String.valueOf(failureCount))
						.replace("{successPercentage}", StringUtils.defaultString(successPercentage))
						.replace("{totalAmount}", CURRENCY_FORMAT.format(totalAmount))
						.replace("{failedConnectionsRows}", StringUtils.defaultString(failedConnectionsRows));

				String subject;
				String body;
				if (customizedMsg.contains("<h2>") && customizedMsg.contains("</h2>")
						&& customizedMsg.indexOf("<h2>") < customizedMsg.indexOf("</h2>")) {
					subject = customizedMsg.substring(customizedMsg.indexOf("<h2>") + 4, customizedMsg.indexOf("</h2>"));
					body = customizedMsg.substring(customizedMsg.indexOf("</h2>") + 5);
				} else {
					subject = "Sewerage Demand Generation Completed - " + cityName + " (" + billingCycle + ")";
					body = customizedMsg;
				}

				Set<String> toRecipients = utils.getTenantEmailIds(Collections.singleton(tenantId), requestInfo);
				if (toRecipients == null || toRecipients.isEmpty()) {
					toRecipients = getToRecipients();
				}

				Email email = Email.builder()
						.emailTo(toRecipients)
						.emailCc(getCcRecipients())
						.subject(subject)
						.body(body)
						.isHTML(true)
						.build();

				swCalculationProducer.push(configs.getEmailNotifTopic(), EmailRequest.builder().requestInfo(requestInfo).email(email).build());
				log.info("Sewerage completion email pushed to Kafka for tenant: {} (To: {}, Cc: {})",
						tenantId, toRecipients, getCcRecipients());
			} catch (Exception e) {
				log.error("Failed to process and send sewerage completion email for tenant: {} | {}", tenantId, e.getMessage(), e);
			}
		});
	}

	private String buildFailedConnectionsRows(String tenantId, Long from, Long to, List<String> allConnectionNos) {
		List<String> successfulConnectionNos = getSuccessfulConnectionNos(tenantId, from, to);
		Set<String> successSet = new HashSet<>(successfulConnectionNos);

		List<String> failedConnectionNos = allConnectionNos.stream()
				.filter(Objects::nonNull)
				.filter(conn -> !successSet.contains(conn))
				.collect(Collectors.toList());

		Map<String, String> failureReasons = new HashMap<>();
		ConcurrentHashMap<String, String> trackedFailures = recentBatchFailures.get(tenantId);
		if (trackedFailures != null) {
			failureReasons.putAll(trackedFailures);
		}
		failureReasons.putAll(getFailureReasons(tenantId, from, to));
		clearFailureTracker(tenantId, allConnectionNos);

		StringBuilder failedRowsBuilder = new StringBuilder();
		if (failedConnectionNos.isEmpty()) {
			failedRowsBuilder.append("<tr><td colspan=\"3\" style=\"padding: 12px 14px; color: #15803d; font-weight: 700; text-align: center;\">All connections processed successfully! No failures reported.</td></tr>");
		} else {
			int count = 1;
			for (String failedConn : failedConnectionNos) {
				if (count > 50) {
					failedRowsBuilder.append("<tr><td colspan=\"3\" style=\"padding: 10px 14px; text-align: center; font-style: italic; color: #475569;\">... and ")
							.append(failedConnectionNos.size() - 50)
							.append(" more failed connections.</td></tr>");
					break;
				}
				String reason = StringUtils.defaultString(
						failureReasons.getOrDefault(failedConn, "Calculation failed / check server logs"),
						"Calculation failed / check server logs");
				failedRowsBuilder.append("<tr style=\"border-bottom: 1px solid #e2e8f0;\">")
						.append("<td style=\"padding: 10px 14px;\">").append(count++).append("</td>")
						.append("<td style=\"padding: 10px 14px; font-weight: 600; color: #0f172a;\">").append(failedConn).append("</td>")
						.append("<td style=\"padding: 10px 14px; color: #b91c1c;\">").append(reason).append("</td>")
						.append("</tr>");
			}
		}
		return failedRowsBuilder.toString();
	}

	private Map<String, Object> getBatchStats(String tenantId, Long from, Long to) {
		String statsQuery = "SELECT COUNT(*) as success_count, COALESCE(SUM(taxamount), 0) as total_amount " +
				"FROM eg_sw_batch_connection_log " +
				"WHERE tenantid = :tenantId AND taxperiodfrom = :from AND taxperiodto = :to";

		Map<String, Object> params = new HashMap<>();
		params.put("tenantId", tenantId);
		params.put("from", from);
		params.put("to", to);

		try {
			return jdbcTemplate.queryForMap(statsQuery, params);
		} catch (Exception e) {
			log.warn("Error executing batch stats query on eg_sw_batch_connection_log: {}", e.getMessage());
			Map<String, Object> emptyMap = new HashMap<>();
			emptyMap.put("success_count", 0L);
			emptyMap.put("total_amount", BigDecimal.ZERO);
			return emptyMap;
		}
	}

	private Map<String, Object> getDirectDemandStats(String tenantId, Long from, Long to) {
		String query = "SELECT COUNT(DISTINCT d.consumercode) as success_count, COALESCE(SUM(dd.taxamount), 0) as total_amount " +
				"FROM egbs_demand_v1 d " +
				"INNER JOIN egbs_demanddetail_v1 dd ON dd.demandid = d.id " +
				"WHERE d.tenantid = :tenantId AND d.taxperiodfrom = :from AND d.taxperiodto = :to " +
				"AND d.businessservice = 'SW' AND d.status = 'ACTIVE'";

		Map<String, Object> params = new HashMap<>();
		params.put("tenantId", tenantId);
		params.put("from", from);
		params.put("to", to);

		try {
			return jdbcTemplate.queryForMap(query, params);
		} catch (Exception e) {
			log.warn("Direct sewerage demand stats query failed: {}", e.getMessage());
			Map<String, Object> emptyMap = new HashMap<>();
			emptyMap.put("success_count", 0L);
			emptyMap.put("total_amount", BigDecimal.ZERO);
			return emptyMap;
		}
	}

	private List<String> getSuccessfulConnectionNos(String tenantId, Long from, Long to) {
		String query = "SELECT connectionno FROM eg_sw_batch_connection_log " +
				"WHERE tenantid = :tenantId AND taxperiodfrom = :from AND taxperiodto = :to";

		Map<String, Object> params = new HashMap<>();
		params.put("tenantId", tenantId);
		params.put("from", from);
		params.put("to", to);

		try {
			List<String> list = jdbcTemplate.queryForList(query, params, String.class);
			if (list != null && !list.isEmpty()) {
				return list;
			}
		} catch (Exception e) {
			log.warn("Failed to query successful sewerage connections list from log: {}", e.getMessage());
		}

		String directQuery = "SELECT DISTINCT d.consumercode FROM egbs_demand_v1 d " +
				"WHERE d.tenantid = :tenantId AND d.taxperiodfrom = :from AND d.taxperiodto = :to " +
				"AND d.businessservice = 'SW' AND d.status = 'ACTIVE'";
		try {
			return jdbcTemplate.queryForList(directQuery, params, String.class);
		} catch (Exception e) {
			log.warn("Failed to query successful sewerage connections list directly: {}", e.getMessage());
			return new ArrayList<>();
		}
	}

	private Map<String, String> getFailureReasons(String tenantId, Long from, Long to) {
		Map<String, String> results = new HashMap<>();
		String query = "SELECT connectionno, errormessage FROM eg_sw_demand_generation_error " +
				"WHERE tenantid = :tenantId AND fromdate = :from AND todate = :to";

		Map<String, Object> params = new HashMap<>();
		params.put("tenantId", tenantId);
		params.put("from", from);
		params.put("to", to);

		try {
			List<Map<String, Object>> rows = jdbcTemplate.queryForList(query, params);
			for (Map<String, Object> row : rows) {
				String conn = (String) row.get("connectionno");
				String msg = (String) row.get("errormessage");
				if (conn != null) {
					results.put(conn, msg != null ? msg : "Calculation failed");
				}
			}
		} catch (Exception e) {
			log.debug("Table eg_sw_demand_generation_error not available: {}", e.getMessage());
		}
		return results;
	}

	private SimpleDateFormat getIstDateFormat(String pattern) {
		SimpleDateFormat sdf = new SimpleDateFormat(pattern);
		sdf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
		return sdf;
	}
}
