package org.egov.rl.services.models;

import java.util.List;

import javax.validation.Valid;

import org.egov.common.contract.request.RequestInfo;

import com.fasterxml.jackson.annotation.JsonAlias;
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
public class PropertyRequest {

	@JsonProperty("RequestInfo")
	@JsonAlias({"requestInfo"})
	private RequestInfo requestInfo;

	@JsonProperty("tenantId")
	private String tenantId;

	@Valid
	@JsonProperty("RLProperties")
	@JsonAlias({"RLProperty", "properties", "Property"})
	private List<RLProperty> properties;
}
