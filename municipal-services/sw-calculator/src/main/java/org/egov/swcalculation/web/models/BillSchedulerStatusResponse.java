package org.egov.swcalculation.web.models;

import java.util.List;

import javax.validation.Valid;

import org.egov.common.contract.response.ResponseInfo;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Response wrapper for scheduler status summary search API.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Setter
@Builder
public class BillSchedulerStatusResponse {

	@JsonProperty("ResponseInfo")
	private ResponseInfo responseInfo;

	@JsonProperty("billSchedulerStatuses")
	@Valid
	private List<BillSchedulerStatusSummary> billSchedulerStatuses;

}
