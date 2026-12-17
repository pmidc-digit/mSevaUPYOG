package org.egov.wscalculation.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MeterReadingDeletionRequest {

    @JsonProperty("meterReadingId")
    private String meterReadingId;

    @JsonProperty("tenantId")
    private String tenantId;

    @JsonProperty("connectionNo")
    private String connectionNo;

    @JsonProperty("relatedSwConnection")
    private String relatedSwConnection;

    @JsonProperty("demands")
    private List<CancelDemandReq> demands;

    @JsonProperty("createdBy")
    private String createdBy;

    @JsonProperty("lastModifiedBy")
    private String lastModifiedBy;

    @JsonProperty("createdTime")
    private Long createdTime;

    @JsonProperty("lastModifiedTime")
    private Long lastModifiedTime;

}
