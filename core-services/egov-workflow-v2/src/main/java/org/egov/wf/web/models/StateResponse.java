package org.egov.wf.web.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;
import lombok.ToString;

import org.egov.common.contract.response.ResponseInfo;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@ToString
public class StateResponse {

    @JsonProperty("ResponseInfo")
    private ResponseInfo responseInfo;

    @JsonProperty("States")
    @Valid
    @NotNull
    private List<State> states;


    public StateResponse addBusinessServiceItem(State stateItem) {
        if (this.states == null) {
            this.states = new ArrayList<>();
        }
        this.states.add(stateItem);
        return this;
    }



}
