package org.egov.wscalculation.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Search criteria for querying recent bill scheduler runs along with connection status counts.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@ToString
public class BillSchedulerStatusSearchCriteria {

	@JsonProperty("schedulerId")
	private String schedulerId;

	@JsonProperty("tenantId")
	private String tenantId;

	@JsonProperty("locality")
	private String locality;

	@JsonProperty("batch")
	private String batch;

	@JsonProperty("group")
	private String group;

	@JsonProperty("status")
	private String status;

	@JsonProperty("billingcyclestartdate")
	private Long billingcycleStartdate;

	@JsonProperty("billingcycleenddate")
	private Long billingcycleEnddate;

	@JsonProperty("limit")
	private Integer limit;

}
