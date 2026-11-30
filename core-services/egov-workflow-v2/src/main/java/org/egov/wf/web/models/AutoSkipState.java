package org.egov.wf.web.models;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.annotations.ApiModel;
import lombok.*;
import org.springframework.validation.annotation.Validated;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/**
 * Model representing a workflow auto-skip state configuration
 */
@ApiModel(description = "Holds workflow auto-skip state configuration")
@Validated
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@ToString
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AutoSkipState {

    @JsonProperty("id")
    private String id;

    @NotNull
    @Size(max = 64)
    @JsonProperty("tenantId")
    private String tenantId;

    @NotNull
    @Size(max = 64)
    @JsonProperty("businessService")
    private String businessService;

    @Size(max = 64)
    @JsonProperty("module")
    private String module;

    @Size(max = 256)
    @JsonProperty("state")
    private String state;

    @JsonProperty("isActive")
    private Boolean isActive;

    @Size(max = 1024)
    @JsonProperty("comment")
    private String comment;

    @Valid
    @JsonProperty("auditDetails")
    private AuditDetails auditDetails;
}
