package org.egov.swcalculation.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Summary of a bill scheduler run including total, success, failure, and initiated connection counts.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class BillSchedulerStatusSummary {

	@JsonProperty("id")
	private String id;

	@JsonProperty("tenantId")
	private String tenantId;

	@JsonProperty("locality")
	private String locality;

	@JsonProperty("group")
	private String group;

	@JsonProperty("transactionType")
	private String transactionType;

	@JsonProperty("status")
	private BillStatus status;

	@JsonProperty("billingcycleStartdate")
	private Long billingcycleStartdate;

	@JsonProperty("billingcycleEnddate")
	private Long billingcycleEnddate;

	@JsonProperty("totalConnections")
	private Long totalConnections;

	@JsonProperty("successCount")
	private Long successCount;

	@JsonProperty("failureCount")
	private Long failureCount;

	@JsonProperty("initiatedCount")
	private Long initiatedCount;

	@JsonProperty("lastConnectionUpdatedTime")
	private Long lastConnectionUpdatedTime;

	@JsonProperty("auditDetails")
	private AuditDetails auditDetails;

}
