package org.egov.wf.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AutoJumpConfig {

    @JsonProperty("id")
    @Size(max = 64)
    private String id;

    @JsonProperty("roleCode")
    @NotNull
    @Size(max = 256)
    private String roleCode;

    @JsonProperty("tenantId")
    @NotNull
    @Size(max = 64)
    private String tenantId;

    @JsonProperty("category")
    @NotNull
    @Size(max = 256)
    private String category;

    @JsonProperty("subcategory")
    @NotNull
    @Size(max = 64)
    private String subcategory;

    @JsonProperty("module")
    @NotNull
    @Size(max = 64)
    private String module;

    @JsonProperty("isActive")
    private Boolean isActive;

    @JsonProperty("auditDetails")
    private AuditDetails auditDetails;
}