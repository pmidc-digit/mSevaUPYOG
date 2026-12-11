package org.egov.pg.utils;

import org.apache.commons.lang3.StringUtils;
import org.egov.pg.config.AppProperties;
import org.egov.pg.web.models.GetBillCriteria;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.text.DecimalFormat;

@Component
public class Utils {

    private static final DecimalFormat CURRENCY_FORMATTER_RUPEE = new DecimalFormat("0.00");
    private static final DecimalFormat CURRENCY_FORMATTER_PAISE = new DecimalFormat("0");

    @Autowired
    private AppProperties appProperties;

    private Utils() {
    };

    public static String formatAmtAsRupee(String txnAmount) {
        return CURRENCY_FORMATTER_RUPEE.format(Double.valueOf(txnAmount));
    }

    public static String formatAmtAsPaise(String txnAmount) {
        return CURRENCY_FORMATTER_PAISE.format(Double.valueOf(txnAmount) * 100);
    }

    public static String convertPaiseToRupee(String paise){
        return new BigDecimal(paise).movePointLeft(2).toPlainString();
    }

    public StringBuilder getDemandSearchUrl(GetBillCriteria getBillCriteria) {
        StringBuilder builder = new StringBuilder();
        if (CollectionUtils.isEmpty(getBillCriteria.getConsumerCodes())) {
            builder = builder.append(appProperties.getBillingServiceHost())
                    .append(appProperties.getDemandSearchEndpoint()).append("?")
                    .append("tenantId=").append(getBillCriteria.getTenantId())
                    .append("&")
                    .append("consumerCode=").append(getBillCriteria.getConsumerCodes())
                    .append("&")
                    .append("status=").append("ACTIVE");
        }
        else {

            builder = builder.append(appProperties.getBillingServiceHost())
                    .append(appProperties.getDemandSearchEndpoint()).append("?")
                    .append("tenantId=").append(getBillCriteria.getTenantId())
                    .append("&")
                    .append("consumerCode=").append(StringUtils.join(getBillCriteria.getConsumerCodes(), ","))
                    .append("&")
                    .append("isPaymentCompleted=false")
                    .append("&")
                    .append("status=").append("ACTIVE");

        }
//        if (getBillCriteria.getFromDate() != null && getBillCriteria.getToDate() != null)
//            builder = builder.append("periodFrom=").append(getBillCriteria.getFromDate())
//                    .append("&")
//                    .append("periodTo=").append(getBillCriteria.getToDate())
//                    .append("&");

        return builder;
    }

}
