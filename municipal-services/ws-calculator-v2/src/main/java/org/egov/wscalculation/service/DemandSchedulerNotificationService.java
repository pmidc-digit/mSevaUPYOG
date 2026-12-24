package org.egov.wscalculation.service;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.wscalculation.config.WSCalculationConfiguration;
import org.egov.wscalculation.constants.WSCalculationConstant;
import org.egov.wscalculation.producer.WSCalculationProducer;
import org.egov.wscalculation.util.NotificationUtil;
import org.egov.wscalculation.web.models.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class DemandSchedulerNotificationService {

	@Autowired
	private WSCalculationConfiguration configs;

	@Autowired
	private WSCalculationProducer wsCalculationProducer;

	@Autowired
	private NotificationUtil notificationUtil;

	private static final DecimalFormat COUNT_FORMAT = new DecimalFormat("#,##,###");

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
	 * Sends an individual demand generation start notice email per eligible ULB/tenant.
	 * Each ULB receives only its own details addressed strictly to that ULB's recipient(s).
	 */
	public void sendStartEmails(List<TenantDemandSummary> summaries, RequestInfo requestInfo) {
		if (!Boolean.TRUE.equals(configs.getIsEmailEnabled())) {
			log.info("Email notifications are disabled. Skipping water demand start emails.");
			return;
		}

		if (summaries == null || summaries.isEmpty()) {
			log.debug("No tenant summaries provided for water demand start email.");
			return;
		}

		String triggerDate = getIstDateFormat("dd-MMM-yyyy hh:mm a").format(new Date());
		boolean isStateLevelLoc = Boolean.TRUE.equals(configs.getIsLocalizationStateLevel());
		String cachedTemplate = null;
		boolean templateLoaded = false;

		for (TenantDemandSummary summary : summaries) {
			if (summary == null || StringUtils.isBlank(summary.getTenantId())) {
				continue;
			}
			String status = StringUtils.defaultIfBlank(summary.getStatus(), "Scheduled");
			if (summary.getConnectionCount() <= 0 || !"Scheduled".equalsIgnoreCase(status)) {
				log.info("Skipping water start email for tenant {} (status={}, connectionCount={})",
						summary.getTenantId(), status, summary.getConnectionCount());
				continue;
			}

			try {
				if (!isStateLevelLoc || !templateLoaded) {
					cachedTemplate = fetchStartTemplate(summary.getTenantId(), requestInfo);
					templateLoaded = true;
				}
				if (StringUtils.isEmpty(cachedTemplate)) {
					log.debug("{} not found in localization service; skipping water start email.",
							WSCalculationConstant.WS_DEMAND_GEN_START_EMAIL_TEMPLATE);
					if (isStateLevelLoc) {
						return;
					}
					continue;
				}
				sendSingleTenantStartNotice(summary, cachedTemplate, triggerDate, requestInfo);
			} catch (Exception e) {
				log.error("Failed to send water start email for tenant {}: {}",
						summary.getTenantId(), e.getMessage(), e);
			}
		}
	}

	/**
	 * Delegates to per-ULB start notices so no consolidated multi-ULB email is ever sent.
	 */
	public void sendConsolidatedStartEmail(List<TenantDemandSummary> summaries, RequestInfo requestInfo) {
		sendStartEmails(summaries, requestInfo);
	}

	public void sendStartEmail(String tenantId, Long from, Long to, int totalCount, RequestInfo requestInfo) {
		if (!Boolean.TRUE.equals(configs.getIsEmailEnabled())) {
			return;
		}

		String formattedFrom = from != null && from > 0 ? getIstDateFormat("dd-MMM-yyyy").format(new Date(from)) : "N/A";
		String formattedTo = to != null && to > 0 ? getIstDateFormat("dd-MMM-yyyy").format(new Date(to)) : "N/A";

		TenantDemandSummary singleSummary = TenantDemandSummary.builder()
				.tenantId(tenantId)
				.cityName(getCityName(tenantId))
				.billingCycle(formattedFrom + " to " + formattedTo)
				.taxPeriodFrom(from)
				.taxPeriodTo(to)
				.connectionCount(totalCount)
				.status("Scheduled")
				.build();

		sendStartEmails(Collections.singletonList(singleSummary), requestInfo);
	}

	private String fetchStartTemplate(String tenantId, RequestInfo requestInfo) {
		try {
			String localizationMessage = notificationUtil.getLocalizationMessages(tenantId, requestInfo);
			if (StringUtils.isBlank(localizationMessage)) {
				return null;
			}
			return notificationUtil.getMessageTemplate(
					WSCalculationConstant.WS_DEMAND_GEN_START_EMAIL_TEMPLATE, localizationMessage);
		} catch (Exception e) {
			log.debug("Unable to fetch water start email template for tenant {}: {}", tenantId, e.getMessage());
			return null;
		}
	}

	private void sendSingleTenantStartNotice(TenantDemandSummary summary, String template, String triggerDate,
			RequestInfo requestInfo) {
		String tenantId = summary.getTenantId();
		String cityDisplay = StringUtils.isNotBlank(summary.getCityName())
				? summary.getCityName()
				: getCityName(tenantId);
		String billingDisplay = StringUtils.defaultIfBlank(summary.getBillingCycle(), "Current Period");
		String formattedFrom = summary.getTaxPeriodFrom() != null && summary.getTaxPeriodFrom() > 0
				? getIstDateFormat("dd-MMM-yyyy").format(new Date(summary.getTaxPeriodFrom())) : "N/A";
		String formattedTo = summary.getTaxPeriodTo() != null && summary.getTaxPeriodTo() > 0
				? getIstDateFormat("dd-MMM-yyyy").format(new Date(summary.getTaxPeriodTo())) : "N/A";
		String status = StringUtils.defaultIfBlank(summary.getStatus(), "Scheduled");
		String formattedCount = COUNT_FORMAT.format(summary.getConnectionCount());
		String statusBadgeColor = "#10b981";

		StringBuilder tableRow = new StringBuilder();
		tableRow.append("<tr style=\"border-bottom: 1px solid #e5e7eb;\">")
				.append("<td style=\"padding: 10px 12px; text-align: center;\">1</td>")
				.append("<td style=\"padding: 10px 12px; font-weight: 600; color: #1f2937;\">")
				.append(StringUtils.defaultString(tenantId)).append("</td>")
				.append("<td style=\"padding: 10px 12px;\">").append(StringUtils.defaultString(cityDisplay)).append("</td>")
				.append("<td style=\"padding: 10px 12px;\">").append(StringUtils.defaultString(billingDisplay)).append("</td>")
				.append("<td style=\"padding: 10px 12px; text-align: right; font-weight: 600; color: #2563eb;\">")
				.append(formattedCount).append("</td>")
				.append("<td style=\"padding: 10px 12px; text-align: center;\"><span style=\"background-color: ")
				.append(statusBadgeColor).append("20; color: ").append(statusBadgeColor)
				.append("; padding: 4px 10px; border-radius: 12px; font-size: 12px; font-weight: bold;\">")
				.append(status).append("</span></td>")
				.append("</tr>");

		String customizedMsg = template
				.replace("{triggerDate}", StringUtils.defaultString(triggerDate))
				.replace("{totalTenants}", "1")
				.replace("{totalConnections}", StringUtils.defaultString(formattedCount))
				.replace("{tenantRows}", tableRow.toString())
				.replace("{tenantId}", StringUtils.defaultString(tenantId))
				.replace("{cityName}", StringUtils.defaultString(cityDisplay))
				.replace("{billingCycle}", StringUtils.defaultString(billingDisplay))
				.replace("{formattedFrom}", StringUtils.defaultString(formattedFrom))
				.replace("{formattedTo}", StringUtils.defaultString(formattedTo))
				.replace("{connectionCount}", StringUtils.defaultString(formattedCount));

		String subject;
		String body;
		int h2Start = customizedMsg.indexOf("<h2>");
		int h2End = customizedMsg.indexOf("</h2>");
		if (h2Start >= 0 && h2End > h2Start) {
			subject = customizedMsg.substring(h2Start + 4, h2End);
			body = customizedMsg.substring(h2End + 5);
			if (!subject.toLowerCase().contains(cityDisplay.toLowerCase())
					&& !subject.toLowerCase().contains(tenantId.toLowerCase())) {
				subject = subject + " - " + cityDisplay + " (" + tenantId + ")";
			}
		} else {
			subject = "Water Demand Generation Scheduled - " + cityDisplay + " (" + tenantId + ")";
			body = customizedMsg;
		}

		Set<String> toRecipients = notificationUtil.getTenantEmailIds(Collections.singleton(tenantId), requestInfo);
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

		wsCalculationProducer.push(configs.getEmailNotifyTopic(),
				EmailRequest.builder().requestInfo(requestInfo).email(email).build());
		log.info("Water start email pushed to Kafka topic {} for tenant {} (To: {}, Cc: {})",
				configs.getEmailNotifyTopic(), tenantId, toRecipients, getCcRecipients());
	}

	private SimpleDateFormat getIstDateFormat(String pattern) {
		SimpleDateFormat sdf = new SimpleDateFormat(pattern);
		sdf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
		return sdf;
	}
}
