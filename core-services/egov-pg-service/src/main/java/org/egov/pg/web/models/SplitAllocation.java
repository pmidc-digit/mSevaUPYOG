package org.egov.pg.web.models;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;

@AllArgsConstructor
@Getter
@Setter
public class SplitAllocation {

    private String subAccId;
    private BigDecimal splitAmount;

}
