package org.egov.rl.services.models;

import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class AreaSearchCriteria {

	@JsonProperty("tenantId")
	private String tenantId;

	@JsonProperty("codes")
	private Set<String> codes;

	@JsonProperty("name")
	private String name;

	@JsonProperty("isActive")
	private Boolean isActive;

	@JsonProperty("limit")
	private Long limit;

	@JsonProperty("offset")
	private Long offset;
}
