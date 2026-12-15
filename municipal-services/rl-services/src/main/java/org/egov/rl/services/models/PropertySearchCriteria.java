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
public class PropertySearchCriteria {

	@JsonProperty("tenantId")
	private String tenantId;

	@JsonProperty("propertyIds")
	private Set<String> propertyIds;

	@JsonProperty("propertyId")
	private String propertyId;

	@JsonProperty("areaCodes")
	private Set<String> areaCodes;

	@JsonProperty("areaCode")
	private String areaCode;

	@JsonProperty("allotmentType")
	private String allotmentType;

	@JsonProperty("propertyName")
	private String propertyName;

	@JsonProperty("isActive")
	private Boolean isActive;

	@JsonProperty("limit")
	private Long limit;

	@JsonProperty("offset")
	private Long offset;
}
