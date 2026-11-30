package org.egov.wf.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.ToString;
import org.egov.common.contract.request.RequestInfo;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;

@Data
@ToString
public class AutoSkipStateRequest {

    @JsonProperty("RequestInfo")
    private RequestInfo requestInfo;

    @Valid
    @NotNull
    @JsonProperty("AutoSkipStates")
    private List<AutoSkipState> autoSkipStates;

    public AutoSkipStateRequest addAutoSkipStateItem(AutoSkipState item) {
        if (this.autoSkipStates == null) {
            this.autoSkipStates = new ArrayList<>();
        }
        this.autoSkipStates.add(item);
        return this;
    }
}
