package org.egov.wf.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;

/**
 * Search criteria for querying eg_wf_auto_skip_state records.
 * Supports filtering on all columns except audit details.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@ToString
public class AutoSkipStateSearchCriteria {

    @JsonProperty("ids")
    private List<String> ids;

    @JsonProperty("tenantId")
    private String tenantId;

    @JsonProperty("businessServices")
    private List<String> businessServices;

    @JsonProperty("modules")
    private List<String> modules;

    @JsonProperty("states")
    private List<String> states;

    @JsonProperty("isActive")
    private Boolean isActive;

    @JsonProperty("comment")
    private String comment;
}
