package org.egov.rl.services.models;

import org.egov.common.contract.request.RequestInfo;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class PropertySearchRequest {

	@JsonProperty("RequestInfo")
	@JsonAlias({"requestInfo"})
	private RequestInfo requestInfo;

	@JsonProperty("searchCriteria")
	@JsonAlias({"criteria", "propertySearchCriteria"})
	private PropertySearchCriteria searchCriteria;
}
