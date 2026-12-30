package org.egov.pg.service;

import org.egov.pg.models.Transaction;
import org.json.JSONObject;

public interface SplitPayoutGateway {

    JSONObject createConfiguredSplitPayout(
            Transaction transaction,
            String businessService,
            String bankSubAccountId,
            String tdrChargeType
    );
}