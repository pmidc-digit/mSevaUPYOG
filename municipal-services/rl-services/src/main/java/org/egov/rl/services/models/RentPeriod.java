package org.egov.rl.services.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.math.BigDecimal;

/**
 * RentPeriod specifies a base rent rate applicable for a specific historical or future date period.
 */
@ToString
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class RentPeriod {

    @JsonProperty("id")
    private String id;

    @JsonProperty("propertyPkId")
    private String propertyPkId;

    @JsonProperty("tenantId")
    private String tenantId;

    @JsonProperty("fromPeriod")
    private String fromPeriod;

    @JsonProperty("toPeriod")
    private String toPeriod;

    @JsonProperty("rent")
    private BigDecimal rent;

    @Builder.Default
    @JsonProperty("active")
    private Boolean active = Boolean.TRUE;

    @JsonProperty("auditDetails")
    private AuditDetails auditDetails;
}
