package org.egov.wf.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;
import lombok.ToString;
import org.egov.common.contract.response.ResponseInfo;

import javax.validation.Valid;
import java.util.List;

@Data
@Builder
@ToString
public class AutoSkipStateResponse {

    @JsonProperty("ResponseInfo")
    private ResponseInfo responseInfo;

    @Valid
    @JsonProperty("AutoSkipStates")
    private List<AutoSkipState> autoSkipStates;
}
