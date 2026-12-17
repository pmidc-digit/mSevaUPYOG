package org.egov.pg.service.jobs.quaterlyReconcilliation;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.pg.config.AppProperties;
import org.egov.pg.constants.PgConstants;
import org.egov.pg.models.Transaction;
import org.egov.pg.repository.Repository;
import org.egov.pg.repository.TransactionRepository;
import org.egov.pg.service.TransactionService;
import org.egov.pg.utils.Utils;
import org.egov.pg.web.models.*;
import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;


/**
 * Updates all transactions in pending state and created in the last 15 minutes
 */
@Component
@Slf4j
public class quarterlyreconcilejob implements Job {

    private static RequestInfo requestInfo;

    @PostConstruct
    public void init() {
        User userInfo = User.builder()
         //.uuid("EARLY_RECONC_JOB")
                .uuid(appProperties.getEgovPgReconciliationSystemUserUuid())
                .type("SYSTEM")
                .roles(Collections.emptyList()).id(0L).build();

        requestInfo = new RequestInfo();
        requestInfo.setUserInfo(userInfo);    }

    @Autowired
    private AppProperties appProperties;
    @Autowired
    private TransactionService transactionService;
    @Autowired
    private TransactionRepository transactionRepository;
    @Autowired
    private Utils utils;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private Repository repository;
    @Autowired
    private RequestInfoWrapper requestInfoWrapper;

    /**
     * Fetch live status for pending transactions
     * that were created for ex, between 15-30 minutes, configurable value
     *
     * @param jobExecutionContext execution context with optional job parameters
     * @throws JobExecutionException
     */
    @Override
    public void execute(JobExecutionContext jobExecutionContext) {

    	long endTime = System.currentTimeMillis();
        long startTime = endTime - TimeUnit.DAYS.toMillis(90);
        log.info("Quarterly reconcilation Started Start Time--- "+startTime+ " ---End Time--- "+endTime);

       // endTime = startTime - appProperties.getEarlyReconcileJobRunInterval();

        List<Transaction> pendingTxns = transactionRepository.fetchTransactionsByTimeRangeWithBillStatus(TransactionCriteria.builder()
                        .txnStatus(Transaction.TxnStatusEnum.PENDING).build(),startTime, endTime);

        log.info("Attempting to reconcile {} pending transactions", pendingTxns.size());

        for (Transaction txn : pendingTxns) {
        	try {
                List<String> consumer = new ArrayList<>();
                consumer.add(txn.getConsumerCode());
                if(txn.getReconciliationAttempts()<3){
                if(txn.getBillStatus().equals(PgConstants.EXPIRED)) {
                    GetBillCriteria getBillCriteria = GetBillCriteria.builder().tenantId(txn.getTenantId()).consumerCodes(consumer).build();
                    StringBuilder url = utils.getDemandSearchUrl(getBillCriteria);
                    requestInfoWrapper.setRequestInfo(requestInfo);
                    DemandResponse res = mapper.convertValue(
                            repository.fetchResult(url, requestInfoWrapper),
                            DemandResponse.class);
                    List<Demand> demands = res.getDemands();
                    BigDecimal totalTaxAmt = BigDecimal.ZERO;
                    BigDecimal totalCollectionAmt = BigDecimal.ZERO;
                    for (Demand demand : demands) {
                        if (demand.getDemandDetails() != null) {
                            for (DemandDetail detail : demand.getDemandDetails()) {
                                if (detail.getTaxAmount() != null) {
                                    totalTaxAmt = totalTaxAmt.add(detail.getTaxAmount());
                                }
                                if (detail.getCollectionAmount() != null) {
                                    totalCollectionAmt = totalCollectionAmt.add(detail.getCollectionAmount());
                                }
                            }
                        }
                    }
                    log.info("totalTaxAmount: {}", totalTaxAmt);
                    log.info("totalCollectionAmount: {}", totalCollectionAmt);
                    if (!totalTaxAmt.equals(totalCollectionAmt)) {
                        UpdateBillStatusReq updateBillStatusReq = UpdateBillStatusReq.builder().consumer(txn.getConsumerCode()).business(txn.getBusinessService()).status(PgConstants.ACTIVE).tenant(txn.getTenantId()).build();
                        log.info("Pushing message to bill status update topic");
                        transactionService.updateOldBillStatus(updateBillStatusReq);
                        Long expiryDate = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(2);
                        transactionRepository.updateBillExpiryDate(expiryDate,txn.getBillId(),txn.getConsumerCode());
                        log.info("Bill status updated..........");
                        int updated = transactionRepository.updateReconciliationAttempts(txn.getTxnId());
                        if (updated == 0) {
                            log.info("Maximum reconciliation attempts reached for txnId: {}", txn.getTxnId());
                            return;
                        }
                        log.info(transactionService.updateTransaction(requestInfo, Collections.singletonMap(PgConstants.PG_TXN_IN_LABEL, txn.getTxnId())).toString());
                        }
                    }
                }
			} catch (Exception e) {
				log.error("Error while reconciling transaction with txnId: " + txn.getTxnId() + " and Consumer Code: " + txn.getConsumerCode(), e);
			}
        }
    }
}
