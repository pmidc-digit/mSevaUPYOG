package org.egov.gccalculation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.egov.gccalculation.constants.GCCalculationConstant;
import org.egov.gccalculation.web.models.BillScheduler.StatusEnum;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.minidev.json.JSONArray;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.mdms.model.MdmsCriteriaReq;
import org.egov.tracer.model.CustomException;
import org.egov.gccalculation.config.GCCalculationConfiguration;
import org.egov.gccalculation.producer.GCCalculationProducer;
import org.egov.gccalculation.repository.BillGeneratorDao;
import org.egov.gccalculation.util.GarbageUtil;
import org.egov.gccalculation.web.models.*;
import org.egov.gccalculation.repository.ServiceRequestRepository;
import org.egov.gccalculation.repository.GCCalculationDao;
import org.egov.gccalculation.util.CalculatorUtil;
import org.egov.gccalculation.util.GCCalculationUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import com.google.common.collect.ImmutableSet;
import com.jayway.jsonpath.JsonPath;

import lombok.extern.slf4j.Slf4j;

import static org.egov.gccalculation.constants.GCCalculationConstant.*;
import static org.egov.gccalculation.web.models.TaxHeadCategory.CHARGES;

@Service
@Slf4j
public class GCCalculationServiceImpl implements GCCalculationService {

	@Autowired
	private PayService payService;

	@Autowired
	private EstimationService estimationService;

	@Autowired
	private CalculatorUtil calculatorUtil;

	@Autowired
	private DemandService demandService;

	@Autowired
	private MasterDataService masterDataService;

	@Autowired
	private GCCalculationDao wSCalculationDao;

	@Autowired
	private ServiceRequestRepository repository;

	@Autowired
	private GCCalculationUtil wSCalculationUtil;

	@Autowired
	private BillGeneratorService billGeneratorService;

	@Autowired
	private GCCalculationProducer producer;

	@Autowired
	private GCCalculationConfiguration configs;

	@Autowired
	private BillGeneratorDao billGeneratorDao;

	@Autowired
	private CalculatorUtil util;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private GarbageUtil waterCessUtil;

	@Autowired
	private MasterDataService mDataService;

	/**
	 * Get CalculationReq and Calculate the Tax Head on Water Charge And Estimation
	 * Charge
	 */
	public List<Calculation> getCalculation(CalculationReq request) {
		if (request == null || CollectionUtils.isEmpty(request.getCalculationCriteria())) {
			return Collections.emptyList();
		}
		List<Calculation> calculations;

		Map<String, Object> masterMap;
		boolean connectionRequest = false;
		String tenantId = request.getCalculationCriteria().get(0).getTenantId();
		// Calculate and create demand for connection
		if (Boolean.TRUE.equals(request.getIsDisconnectionRequest())) {
			connectionRequest = Boolean.TRUE.equals(request.getIsDisconnectionRequest());
			masterMap = masterDataService.loadMasterData(request.getRequestInfo(), tenantId);
			calculations = getCalculations(request, masterMap);
		} else if (Boolean.TRUE.equals(request.getIsconnectionCalculation())) {
			connectionRequest = Boolean.TRUE.equals(request.getIsconnectionCalculation());
			masterMap = masterDataService.loadMasterData(request.getRequestInfo(), tenantId);
			calculations = getCalculations(request, masterMap);
		} else if (Boolean.TRUE.equals(request.getIsReconnectionRequest())) {
			connectionRequest = false;
			masterMap = masterDataService.loadExemptionMaster(request.getRequestInfo(), tenantId);
			calculations = getReconnectionFeeCalculation(request, masterMap);
			log.info("In reconnection request connectionRequest {}", connectionRequest);
		} else {
			// Calculate and create demand for application
			masterMap = masterDataService.loadExemptionMaster(request.getRequestInfo(), tenantId);
			calculations = getFeeCalculation(request, masterMap);
			connectionRequest = Boolean.TRUE.equals(request.getIsconnectionCalculation());
		}
		demandService.generateDemand(request, calculations, masterMap, connectionRequest);
		unsetWaterConnection(calculations);
		return calculations;
	}

	/**
	 * 
	 * 
	 * @param request - Calculation Request Object
	 * @return List of calculation.
	 */
	public List<Calculation> bulkDemandGeneration(CalculationReq request, Map<String, Object> masterMap) {
		List<Calculation> calculations = getCalculations(request, masterMap);
		demandService.generateDemandForBillingCycleInBulk(request, calculations, masterMap, true);
		return calculations;
	}

	
	
	
	
	
	public List<Calculation> bulkbillgeneration(CalculationReq request, Map<String, Object> masterMap) {
		List<Calculation> calculations = getCalculations(request, masterMap);
		demandService.generateDemandForBillingCycleInBulk(request, calculations, masterMap, true);
		return calculations;
	}
	
	
	
	
	
	
	
	/**
	 * 
	 * @param request - Calculation Request Object
	 * @return list of calculation based on request
	 */
	public List<Calculation> getEstimation(CalculationReq request) {
		Map<String, Object> masterData = masterDataService.loadExemptionMaster(request.getRequestInfo(),
				request.getCalculationCriteria().get(0).getTenantId());
		List<Calculation> calculations = getFeeCalculation(request, masterData);
		unsetWaterConnection(calculations);
		return calculations;
	}

	/**
	 * It will take calculation and return calculation with tax head code
	 * 
	 * @param requestInfo              Request Info Object
	 * @param criteria                 Calculation criteria on meter charge
	 * @param estimatesAndBillingSlabs Billing Slabs
	 * @param masterMap                Master MDMS Data
	 * @return Calculation With Tax head
	 */
	public Calculation getCalculation(RequestInfo requestInfo, CalculationCriteria criteria,
			Map<String, List> estimatesAndBillingSlabs, Map<String, Object> masterMap, boolean isConnectionFee,
			boolean isLastElementWithDisconnectionRequest) {

		@SuppressWarnings("unchecked")
		List<TaxHeadEstimate> estimates = estimatesAndBillingSlabs.get("estimates");
		@SuppressWarnings("unchecked")
		List<String> billingSlabIds = estimatesAndBillingSlabs.get("billingSlabIds");
		GarbageConnection waterConnection = criteria.getWaterConnection();

		@SuppressWarnings("unchecked")
		List<TaxHeadMaster> ll = ((List<TaxHeadMaster>) masterMap.get(GCCalculationConstant.TAXHEADMASTER_MASTER_KEY));
        Map<String, TaxHeadCategory> taxHeadCategoryMap = ll.stream()
                .filter(taxHead -> taxHead.getCategory() != null)
                .collect(Collectors.toMap(TaxHeadMaster::getCode, TaxHeadMaster::getCategory, (OldValue, NewValue) -> NewValue));

		BigDecimal taxAmt = BigDecimal.ZERO;
		BigDecimal waterCharge = BigDecimal.ZERO;
		BigDecimal penalty = BigDecimal.ZERO;
		BigDecimal exemption = BigDecimal.ZERO;
		BigDecimal rebate = BigDecimal.ZERO;
		BigDecimal fee = BigDecimal.ZERO;

		Map<String, Object> financialYearMaster = (Map<String, Object>) masterMap
				.get(GCCalculationConstant.BILLING_PERIOD);
		/*
		 * Long fromDate = (Long)
		 * financialYearMaster.get(GCCalculationConstant.STARTING_DATE_APPLICABLES);
		 * Long toDate = (Long)
		 * financialYearMaster.get(GCCalculationConstant.ENDING_DATE_APPLICABLES);
		 */
		Long fromDate = (Long) criteria.getFrom();
		Long toDate = (Long) criteria.getTo();

		if (isLastElementWithDisconnectionRequest) {
			if (waterConnection != null && GCCalculationConstant.PENDING_APPROVAL_FOR_DISCONNECTION
					.equalsIgnoreCase(waterConnection.getApplicationStatus())) {

				String tenantId = requestInfo != null && requestInfo.getUserInfo() != null
						&& requestInfo.getUserInfo().getTenantId() != null ? requestInfo.getUserInfo().getTenantId()
								: criteria.getTenantId();
				List<GarbageConnection> waterConnectionList = calculatorUtil.getWaterConnection(requestInfo,
						criteria.getConnectionNo(), tenantId);
				if (!CollectionUtils.isEmpty(waterConnectionList)) {
					for (GarbageConnection connection : waterConnectionList) {
						if (connection != null && NEW_WATER_CONNECTION.equalsIgnoreCase(connection.getApplicationType())) {
							List<Demand> demandsList = demandService.searchDemandForDisconnectionRequest(
									tenantId,
									Collections.singleton(connection.getConnectionNo()), null, toDate, requestInfo, null,
									isLastElementWithDisconnectionRequest);
							if (!CollectionUtils.isEmpty(demandsList)) {
								Demand demand = demandsList.get(0);
								fromDate = demand.getTaxPeriodFrom();
								toDate = demand.getTaxPeriodTo();
								BigDecimal totalTaxAmount = BigDecimal.ZERO;
								List<DemandDetail> demandDetails = demand.getDemandDetails();
								if (!CollectionUtils.isEmpty(demandDetails)) {
									for (DemandDetail demandDetail : demandDetails) {
										if (demandDetail != null && demandDetail.getTaxAmount() != null) {
											totalTaxAmount = totalTaxAmount.add(demandDetail.getTaxAmount());
										}
									}
								}
								if (fromDate != null && toDate != null && waterConnection.getDateEffectiveFrom() != null) {
									long taxPeriod = Math.round((toDate - fromDate) / 86400000.0);
									long daysOfUsage = Math.round(Math
											.abs(Double.parseDouble(toDate.toString()) - waterConnection.getDateEffectiveFrom())
											/ 86400000.0);
									BigDecimal finalWaterCharge = taxPeriod > 0
											? waterCharge.add(BigDecimal.valueOf(
													(Double.parseDouble(totalTaxAmount.toString()) * daysOfUsage) / taxPeriod))
											: waterCharge;
									criteria.setTo(waterConnection.getDateEffectiveFrom());
									criteria.setFrom(toDate);

									// Calculate water cess for disconnection charge
									BigDecimal waterCess = getWaterCessForDisconnection(masterMap, finalWaterCharge);
									estimates.removeIf(estimate -> estimate != null && WS_WATER_CESS.equals(estimate.getTaxHeadCode()));
									estimates.add(TaxHeadEstimate.builder().taxHeadCode(GCCalculationConstant.WS_WATER_CESS)
											.estimateAmount(waterCess.setScale(2, RoundingMode.CEILING)).build());
									estimates.forEach(estimate -> {
										if (estimate != null && taxHeadCategoryMap.containsKey(estimate.getTaxHeadCode())
												&& CHARGES.equals(taxHeadCategoryMap.get(estimate.getTaxHeadCode()))) {
											estimate.setEstimateAmount(finalWaterCharge);
										}
									});
								}
							}
						}
					}
				}
			}
		}

		for (TaxHeadEstimate estimate : estimates) {

			TaxHeadCategory category = taxHeadCategoryMap.get(estimate.getTaxHeadCode());
			estimate.setCategory(category);
			if (category != null)
				switch (category) {

				case CHARGES:
					waterCharge = waterCharge.add(estimate.getEstimateAmount());
					break;

				case PENALTY:
					penalty = penalty.add(estimate.getEstimateAmount());
					break;

				case REBATE:
					rebate = rebate.add(estimate.getEstimateAmount());
					break;

				case EXEMPTION:
					exemption = exemption.add(estimate.getEstimateAmount());
					break;
				case FEE:
					fee = fee.add(estimate.getEstimateAmount());
					break;
				default:
					taxAmt = taxAmt.add(estimate.getEstimateAmount());
					break;
				}
		}
		TaxHeadEstimate decimalEstimate = payService.roundOfDecimals(taxAmt.add(penalty).add(waterCharge).add(fee),
				rebate.add(exemption), isConnectionFee);
		if (null != decimalEstimate) {
			decimalEstimate.setCategory(taxHeadCategoryMap.get(decimalEstimate.getTaxHeadCode()));
			estimates.add(decimalEstimate);
			if (decimalEstimate.getEstimateAmount().compareTo(BigDecimal.ZERO) >= 0)
				taxAmt = taxAmt.add(decimalEstimate.getEstimateAmount());
			else
				rebate = rebate.add(decimalEstimate.getEstimateAmount());
		}

		BigDecimal totalAmount = taxAmt.add(penalty).add(rebate).add(exemption).add(waterCharge).add(fee);
		return Calculation.builder().totalAmount(totalAmount).taxAmount(taxAmt).penalty(penalty).exemption(exemption)
				.from(fromDate).to(toDate).charge(waterCharge).fee(fee).waterConnection(waterConnection).rebate(rebate)
				.tenantId(criteria.getTenantId()).taxHeadEstimates(estimates).billingSlabIds(billingSlabIds)
				.connectionNo(criteria.getConnectionNo()).applicationNO(criteria.getApplicationNo()).build();
	}

	/**
	 * 
	 * @param request   would be calculations request
	 * @param masterMap master data
	 * @return all calculations including water charge and taxhead on that
	 */
	public List<Calculation> getCalculations(CalculationReq request, Map<String, Object> masterMap) {
	    List<Calculation> calculations = new ArrayList<>(request.getCalculationCriteria().size());
	    Set<String> errorConsumerCodes = new HashSet<>(); // Track consumers with errors
	    Map<String, CalculationCriteria> latestCriteriaMap = new HashMap<>(); // consumerCode -> latest criteria

	    for (CalculationCriteria criteria : request.getCalculationCriteria()) {
	        try {
	            Map<String, List> estimationMap = estimationService.getEstimationMap(criteria, request, masterMap);
	            ArrayList<?> billingFrequencyMap = (ArrayList<?>) masterMap.get(GCCalculationConstant.Billing_Period_Master);
	            masterDataService.enrichBillingPeriod(criteria, billingFrequencyMap, masterMap,

                    criteria.getWaterConnection().getConnectionType(),
                    criteria.getWaterConnection().getFrequency_of_garbage_collection());
                Calculation calculation = null;
	            if (Boolean.TRUE.equals(request.getIsDisconnectionRequest())) {
	                if (criteria.getApplicationNo() != null && criteria.getApplicationNo().equals(
	                        request.getCalculationCriteria()
	                               .get(request.getCalculationCriteria().size() - 1).getApplicationNo())) {
	                    calculation = getCalculation(request.getRequestInfo(), criteria, estimationMap, masterMap, true, true);
	                }
	            } else if (Boolean.TRUE.equals(request.getIsReconnectionRequest())) {
	                if (criteria.getApplicationNo() != null && criteria.getApplicationNo().equals(
	                        request.getCalculationCriteria()
	                               .get(request.getCalculationCriteria().size() - 1).getApplicationNo())) {
	                    calculation = getCalculation(request.getRequestInfo(), criteria, estimationMap, masterMap, true, false);
	                }
	            } else {
	                calculation = getCalculation(request.getRequestInfo(), criteria, estimationMap, masterMap, true, false);
	            }

	            if (calculation != null) {
	                calculations.add(calculation);
	            }

	        } catch (Exception ex) {
	        	   log.error("Error processing calculation for applicationNo {}: {}", 
	                       criteria != null ? criteria.getApplicationNo() : "null", ex.getMessage(), ex);

	               trackLatestCriteriaPerConsumer(latestCriteriaMap, criteria);

	        }
	    }
	    
	    for (Map.Entry<String, CalculationCriteria> entry : latestCriteriaMap.entrySet()) {
	        DemandGenerationError demandGenerationError = getDemandGenerationError(entry.getValue(), "Error during calculation");
	        if (demandGenerationError != null) {
	            producer.push(configs.getDemandGenerationErrorTopic(), demandGenerationError);
	        }
	    }
	    return calculations;
	}

	
	/**
	 * Helper method to track the latest criteria per consumerCode
	 */
	private void trackLatestCriteriaPerConsumer(Map<String, CalculationCriteria> latestCriteriaMap, CalculationCriteria criteria) {
	    if (criteria == null || criteria.getConnectionNo() == null) return;

	    CalculationCriteria existing = latestCriteriaMap.get(criteria.getConnectionNo());
	    if (existing == null || (criteria.getFrom() != null && existing.getFrom() != null
	            && criteria.getFrom() > existing.getFrom())) {
	        latestCriteriaMap.put(criteria.getConnectionNo(), criteria);
	    }
	}
	
	private static DemandGenerationError getDemandGenerationError(CalculationCriteria criteria, String errorMsg) {
		DemandGenerationError error = new DemandGenerationError();
		if (criteria != null && errorMsg != null) {
			error.setConnectionNo(criteria.getConnectionNo());
			error.setTenantId(criteria.getTenantId());
			error.setToDate(criteria.getTo());
			error.setFromDate(criteria.getFrom());
			error.setAssessmentYear(criteria.getAssessmentYear());

			if (criteria.getWaterConnection() != null){
			error.setPropertyId(criteria.getWaterConnection().getPropertyId());
			}

			error.setErrorMessage(errorMsg);
		}
		return error;
	}

	@Override
	public void jobScheduler() {
		// TODO Auto-generated method stub
		ArrayList<String> tenantIds = wSCalculationDao.searchTenantIds();

		for (String tenantId : tenantIds) {
			RequestInfo requestInfo = new RequestInfo();
			User user = new User();
			user.setTenantId(tenantId);
			requestInfo.setUserInfo(user);
			String jsonPath = GCCalculationConstant.JSONPATH_ROOT_FOR_BilingPeriod;
			MdmsCriteriaReq mdmsCriteriaReq = calculatorUtil.getBillingFrequency(requestInfo, tenantId);
			StringBuilder url = calculatorUtil.getMdmsSearchUrl();
			Object res = repository.fetchResult(url, mdmsCriteriaReq);
			if (res == null) {
				throw new CustomException("MDMS_ERROR_FOR_BILLING_FREQUENCY",
						"ERROR IN FETCHING THE BILLING FREQUENCY");
			}
			ArrayList<?> mdmsResponse = JsonPath.read(res, jsonPath);
			getBillingPeriod(mdmsResponse, requestInfo, tenantId);
		}
	}

	@SuppressWarnings("unchecked")
	public void getBillingPeriod(ArrayList<?> mdmsResponse, RequestInfo requestInfo, String tenantId) {
		if (CollectionUtils.isEmpty(mdmsResponse)) {
			log.info("No billing period master data found for tenant: {}", tenantId);
			return;
		}
		log.info("Billing Frequency Map {}", mdmsResponse);
		Map<String, Object> master = (Map<String, Object>) mdmsResponse.get(0);
		LocalDateTime demandStartingDate = LocalDateTime.now();
		Object rawDemandGenerateDate = master != null ? master.get(GCCalculationConstant.Demand_Generate_Date_String) : null;
		if (!(rawDemandGenerateDate instanceof Number)) {
			return;
		}
		long rawVal = ((Number) rawDemandGenerateDate).longValue();
		long demandGenerateDay = rawVal >= 86400000L ? rawVal / 86400000L
				: (rawVal >= 86400L ? rawVal / 86400L : rawVal);

		String connectionType = "Non-metred";

		if (demandStartingDate.getDayOfMonth() == demandGenerateDay) {

			ArrayList<String> connectionNos = wSCalculationDao.searchConnectionNos(connectionType, tenantId);
			for (String connectionNo : connectionNos) {

				CalculationReq calculationReq = new CalculationReq();
				CalculationCriteria calculationCriteria = new CalculationCriteria();
				calculationCriteria.setTenantId(tenantId);
				calculationCriteria.setConnectionNo(connectionNo);

				List<CalculationCriteria> calculationCriteriaList = new ArrayList<>();
				calculationCriteriaList.add(calculationCriteria);

				calculationReq.setRequestInfo(requestInfo);
				calculationReq.setCalculationCriteria(calculationCriteriaList);
				calculationReq.setIsconnectionCalculation(true);
				getCalculation(calculationReq);

			}
		}
	}




	/**
	 * Generate Demand Based on Time (Monthly, Quarterly, Yearly)
	 */
	public void generateDemandBasedOnTimePeriod(RequestInfo requestInfo, BulkBillCriteria bulkBillCriteria) {
		DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
		LocalDateTime date = LocalDateTime.now();
		log.info("Time schedule start for garbage demand generation on : " + date.format(dateTimeFormatter));
		List<String> tenantIds = new ArrayList<>();

		if (bulkBillCriteria != null) {
			if (!CollectionUtils.isEmpty(bulkBillCriteria.getTenantIds())) {
				tenantIds.addAll(bulkBillCriteria.getTenantIds());
			} else if (bulkBillCriteria.getTenantId() != null && !bulkBillCriteria.getTenantId().trim().isEmpty()) {
				tenantIds.add(bulkBillCriteria.getTenantId().trim());
			}
		}

		if (tenantIds.isEmpty() && requestInfo != null && requestInfo.getMsgId() != null) {
			String msgId = requestInfo.getMsgId();
			String[] msgParts = msgId.split("\\|");
			String candidate = msgParts.length > 1 ? msgParts[1].trim() : msgId.trim();
			if (candidate.contains(".")) {
				tenantIds.add(candidate);
			}
		}

		if (tenantIds.isEmpty()) {
			MdmsCriteriaReq mdmsCriteriaReq = calculatorUtil.gettenants(requestInfo);
			StringBuilder url = calculatorUtil.getMdmsSearchUrl();
			Object res = repository.fetchResult(url, mdmsCriteriaReq);

			if (res == null) {
				throw new CustomException("MDMS_ERROR_FOR_BILLING_FREQUENCY",
						"ERROR IN FETCHING THE BILLING FREQUENCY");
			} else if (res instanceof Map) {
				Map<String, Object> resMap = (Map<String, Object>) res;
				Object mdmsResObj = resMap.get("MdmsRes");
				if (mdmsResObj instanceof Map) {
					Map<String, Object> mdmsRes = (Map<String, Object>) mdmsResObj;
					Object tenantObj = mdmsRes.get("tenant");
					if (tenantObj instanceof Map) {
						Map<String, Object> tenant = (Map<String, Object>) tenantObj;
						Object garbageObj = tenant.get("garbage");
						if (garbageObj instanceof List) {
							List<Object> garbageList = (List<Object>) garbageObj;
							for (Object obj : garbageList) {
								if (obj instanceof Map) {
									Map<String, Object> garbageMap = (Map<String, Object>) obj;
									Object codeObj = garbageMap.get("code");
									if (codeObj != null) {
										tenantIds.add(codeObj.toString());
									}
								}
							}
						}
					}
				}
			}
		}
		if (tenantIds.isEmpty()) {
			log.info("No tenants are found for generating demand");
			return;
		}
		log.info("Tenant Ids : {}", tenantIds);
		tenantIds.forEach(tenantId -> {
			try {
				if (requestInfo != null && requestInfo.getUserInfo() != null) {
					requestInfo.getUserInfo().setTenantId(tenantId);
				}
				// Generate monthly demands
				log.info("Generating monthly demands for tenant: {}", tenantId);
				generateMonthlyDemandsForTenant(tenantId, requestInfo);
				// Generate quarterly demands
				log.info("Generating quarterly demands for tenant: {}", tenantId);
				generateQuarterlyDemandsForTenant(tenantId, requestInfo);

			} catch (Exception e) {
				log.error("Exception occurred while generating demand for tenant: {}", tenantId, e);
			}
		});
	}

    /**



     * Generate demands for monthly connections in a tenant


     */


    private void generateMonthlyDemandsForTenant(String tenantId, RequestInfo requestInfo) {

        try {
            // Load master data (includes billing slabs with both monthly and quarterly cycles)
            Map<String, Object> masterMap = masterDataService.loadMasterData(requestInfo, tenantId);
            // Load monthly tax periods from MonthlyTaxPeriods.json
            List<TaxPeriod> monthlyTaxPeriods = calculatorUtil.getMonthlyTaxPeriodsFromMDMS(requestInfo, tenantId);
            if (monthlyTaxPeriods == null || monthlyTaxPeriods.isEmpty()) {
                log.info("No monthly tax periods found for tenant: {}", tenantId);
                return;
            }
            // Get current monthly period (most recent one that hasn't passed)
            long currentTime = System.currentTimeMillis();
            TaxPeriod currentPeriod = null;
            for (TaxPeriod period : monthlyTaxPeriods) {
                if (period.getFromDate() <= currentTime && period.getToDate() >= currentTime) {
                    currentPeriod = period;
                    break;
                }
            }
            // If no current period found, use the next upcoming period
            if (currentPeriod == null) {
                for (TaxPeriod period : monthlyTaxPeriods) {
                    if (period.getFromDate() > currentTime) {
                        currentPeriod = period;
                        break;
                    }
                }
            }
            if (currentPeriod == null) {
                log.warn("No valid current or upcoming monthly tax period found for tenant: {}", tenantId);
                return;
            }
            Long taxPeriodFrom = currentPeriod.getFromDate();
            Long taxPeriodTo = currentPeriod.getToDate();
//			log.info("Monthly billing period for {}: {} from {} to {}",
//					tenantId, currentPeriod.getPeriodName(), taxPeriodFrom, taxPeriodTo);
            // Set requestInfo key to indicate monthly processing
            requestInfo.setKey("MONTHLY");
            // Generate demands for monthly connections
            demandService.generateDemandForULB(masterMap, requestInfo, tenantId,
                    taxPeriodFrom, taxPeriodTo);
        } catch (Exception e) {
            log.error("Error generating monthly demands for tenant: {}", tenantId, e);
        }
    }
    
    /**
     * Generate demands for quarterly connections in a tenant
     */
    private void generateQuarterlyDemandsForTenant(String tenantId, RequestInfo requestInfo) {
        try {
            // Load master data (includes billing period and tax periods from billing-service)

            Map<String, Object> masterMap = masterDataService.loadMasterData(requestInfo, tenantId);
            // Get quarterly billing period configuration from MDMS
            ArrayList<?> billingFrequencyMap = (ArrayList<?>) masterMap
                    .get(GCCalculationConstant.Billing_Period_Master);
            if (billingFrequencyMap == null || billingFrequencyMap.isEmpty()) {
                log.warn("No billing frequency map found for tenant: {}", tenantId);
                return;
            }
            // Enrich with quarterly period dates from billing-service
            // This populates BILLING_PERIOD with tax period dates from billing-service
            masterDataService.enrichBillingPeriod(null, billingFrequencyMap, masterMap,
                    GCCalculationConstant.nonMeterdConnection, "quaterly");
            Map<String, Object> financialYearMaster = (Map<String, Object>) masterMap
                    .get(GCCalculationConstant.BILLING_PERIOD);
            if (financialYearMaster == null) {
                log.warn("No financial year master (BILLING_PERIOD) found for tenant: {}", tenantId);
                return;
            }
            Long taxPeriodFrom = (Long) financialYearMaster.get(GCCalculationConstant.STARTING_DATE_APPLICABLES);
            Long taxPeriodTo = (Long) financialYearMaster.get(GCCalculationConstant.ENDING_DATE_APPLICABLES);
            if (taxPeriodFrom == null || taxPeriodTo == null || taxPeriodFrom == 0 || taxPeriodTo == 0) {
                log.warn("No valid quarterly billing periods for tenant: {}", tenantId);
                return;
            }
            log.info("Quarterly billing period for {}: from {} to {}", tenantId, taxPeriodFrom, taxPeriodTo);
            // Set requestInfo key to indicate quarterly processing
            requestInfo.setKey("QUARTERLY");
            // Generate demands for quarterly connections
            demandService.generateDemandForULB(masterMap, requestInfo, tenantId,
                    taxPeriodFrom, taxPeriodTo);
        } catch (Exception e) {
            log.error("Error generating quarterly demands for tenant: {}", tenantId, e);
        }
    }
    public List<GarbageConnection> getConnnectionWithPendingDemand(RequestInfo requestInfo,
																   BulkBillCriteria bulkBillCriteria) {
		return demandService.getConnectionPendingForDemand(requestInfo, bulkBillCriteria.getTenantId());
	}

	public String generateDemandForConsumerCodeBasedOnTimePeriod(RequestInfo requestInfo,
			BulkBillCriteria bulkBillCriteria) {
		DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
		LocalDateTime date = LocalDateTime.now();
		log.info("Going to generate Demand of Consumer Code" + bulkBillCriteria.getConsumerCode());

		if (bulkBillCriteria.getTenantId() == null)
			return "Tenant Id should not be null.";
		log.info("Tenant Ids : " + bulkBillCriteria.getTenantId());
		String msg = demandService.generateDemandForConsumerCode(requestInfo, bulkBillCriteria);

		return msg;
	}

	// Single Demand Generation

	public String generateSingleDemand(SingleDemand singledemand) {
		String tempvariable = null;
		DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
		LocalDateTime date = LocalDateTime.now();
		log.info("Time schedule start for water demand generation on : " + date.format(dateTimeFormatter));
//		List<String> tenantIds = wSCalculationDao.getTenantId();
		List<String> tenantIds = new ArrayList<>();
		String tenat = singledemand.getTenantId();
		tenantIds.add(tenat);
		if (tenantIds.isEmpty()) {
			log.info("No tenants are found for generating demand");

		}
		log.info("Tenant Ids : " + tenantIds.toString());

		try {

			tempvariable = demandService.SingleDemandGenerate(tenat, singledemand);

		} catch (Exception e) {
			log.error("Exception occured while generating demand for tenant: " + tenat);
			e.printStackTrace();
		}
		return tempvariable;
	}

	/**
	 * Generate bill Based on Time (Monthly, Quarterly, Yearly)
	 */
	public void generateBillBasedLocality(RequestInfo requestInfo) {
		DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
		LocalDateTime date = LocalDateTime.now();
		log.info("Time schedule start for water bill generation on : " + date.format(dateTimeFormatter));

		BillGenerationSearchCriteria criteria = new BillGenerationSearchCriteria();
		criteria.setStatus(GCCalculationConstant.INITIATED_CONST);
		
/* Previously, we fetched all localities without filtering by status. Now, we are updating the logic to pick only those localities where the status is "INITIATED".
Additionally, from the group-based list for Patiala, we now pick only those entries where: The group is not configured (i.e., group is null or empty), and The status is also "INITIATED".
So, both lists are now filtered to include only records with INITIATED status, with an extra condition for Patiala that the group should not be present.  */		
  
		List<BillScheduler> billSchedularLocality = billGeneratorService.getBillGenerationDetails(criteria);
		List<BillScheduler> billSchedulargrouplist = billGeneratorService.getBillGenerationGroup(criteria);
		List<BillScheduler> billSchedularList = new ArrayList<>();

		Set<String> seenIds = new HashSet<>();

		for (BillScheduler scheduler : billSchedularLocality) {
		    if (scheduler.getId() != null && seenIds.add(scheduler.getId())) {
		        billSchedularList.add(scheduler);
		    }
		}

		for (BillScheduler scheduler : billSchedulargrouplist) {
		    if (scheduler.getId() != null && seenIds.add(scheduler.getId())) {
		        billSchedularList.add(scheduler);
		    }
		}
		
		if (billSchedularList.isEmpty())
			return;
		log.info("billSchedularList count : " + billSchedularList.size());
		for (BillScheduler billSchedular : billSchedularList) {
			try {

				billGeneratorDao.updateBillSchedularStatus(billSchedular.getId(), StatusEnum.INPROGRESS);
				log.info("Updated Bill Schedular Status To INPROGRESS");
				List<String> connectionNos = null;
				if (requestInfo != null && requestInfo.getUserInfo() != null) {
					requestInfo.getUserInfo().setTenantId(billSchedular.getTenantId() != null ? billSchedular.getTenantId()
							: requestInfo.getUserInfo().getTenantId());
				}
				RequestInfoWrapper requestInfoWrapper = RequestInfoWrapper.builder().requestInfo(requestInfo).build();
				
				if ("pb.patiala".equalsIgnoreCase(billSchedular.getTenantId()) &&
					    billSchedular.getGrup() != null && !billSchedular.getGrup().isEmpty()) {
					    
					    connectionNos = wSCalculationDao.getConnectionsNoByGroups(
					        billSchedular.getTenantId(),
					        GCCalculationConstant.nonMeterdConnection,
					        billSchedular.getGrup()
					    );

					} else {
					    connectionNos = wSCalculationDao.getConnectionsNoByLocality(
					        billSchedular.getTenantId(),
					        GCCalculationConstant.nonMeterdConnection,
					        billSchedular.getLocality()
					    );
					}
				// connectionNos.add("0603000002");
				// connectionNos.add("0603009718");
				// connectionNos.add("0603000001");
				if (connectionNos == null || connectionNos.isEmpty()) {
					billGeneratorDao.updateBillSchedularStatus(billSchedular.getId(), StatusEnum.COMPLETED);
					continue;
				}

				Collection<List<String>> partitionConectionNoList = partitionBasedOnSize(connectionNos,
						configs.getBulkBillGenerateCount());
				log.info(
						"partitionConectionNoList size: {}, Producer ConsumerCodes size : {} and BulkBillGenerateCount: {}",
						partitionConectionNoList.size(), connectionNos.size(), configs.getBulkBillGenerateCount());
				int threadSleepCount = 1;
				int count = 1;
				for (List<String> conectionNoList : partitionConectionNoList) {

					BillGeneratorReq billGeneraterReq = BillGeneratorReq.builder()
							.requestInfoWrapper(requestInfoWrapper).tenantId(billSchedular.getTenantId())
							.consumerCodes(ImmutableSet.copyOf(conectionNoList)).billSchedular(billSchedular).build();

					
					String localityCode;

					if (billSchedular.getLocality() != null && !billSchedular.getLocality().trim().isEmpty()) {
					    localityCode = billSchedular.getLocality();
					} else if (billSchedular.getGrup() != null && !billSchedular.getGrup().trim().isEmpty()) {
					    localityCode = billSchedular.getGrup();
					} else {
					    localityCode = "NA";
					}
					
					int batchCount = count;       
					String tenantId = billSchedular.getTenantId();
					String cityName = "Unknown";

					if (tenantId != null && tenantId.contains(".")) {
					    String citySuffix = tenantId.substring(tenantId.indexOf('.') + 1).trim();
					    if (!citySuffix.isEmpty()) {
					        cityName = citySuffix.substring(0, 1).toUpperCase() + citySuffix.substring(1).toLowerCase();
					    }
					}

					String key = cityName + "-" + localityCode + "-" + batchCount;
					producer.push(configs.getBillGenerateSchedulerTopic(), key, billGeneraterReq);
					log.info("Bill Scheduler pushed connections size: {} to kafka topic of batch no: {}",
							conectionNoList.size(), count++);

					if (threadSleepCount == 2) {
						// Pausing the controller for 10 seconds after every two batches pushed to Kafka
						// topic
						Thread.sleep(2000);
						threadSleepCount = 1;
					}
					threadSleepCount++;

				}
				billGeneratorDao.updateBillSchedularStatus(billSchedular.getId(), StatusEnum.COMPLETED);
				log.info("Updated Bill Schedular Status To COMPLETED");

			} catch (Exception e) {
				log.error("Exception occurred while generating bills for tenant {} and locality: {}",
						billSchedular.getTenantId(), billSchedular.getLocality(), e);
			}

		}
	}

	/**
	 * 
	 * @param request   - Calculation Request Object
	 * @param masterMap - Master MDMS Data
	 * @return list of calculation based on estimation criteria
	 */
	List<Calculation> getFeeCalculation(CalculationReq request, Map<String, Object> masterMap) {
		List<Calculation> calculations = new ArrayList<>(request.getCalculationCriteria().size());
		for (CalculationCriteria criteria : request.getCalculationCriteria()) {
			Map<String, List> estimationMap = estimationService.getFeeEstimation(criteria, request.getRequestInfo(),
					masterMap);
			masterDataService.enrichBillingPeriodForFee(masterMap);
			Calculation calculation = getCalculation(request.getRequestInfo(), criteria, estimationMap, masterMap,
					false, false);
			calculations.add(calculation);
		}
		return calculations;
	}

	List<Calculation> getReconnectionFeeCalculation(CalculationReq request, Map<String, Object> masterMap) {
		List<Calculation> calculations = new ArrayList<>(request.getCalculationCriteria().size());
		for (CalculationCriteria criteria : request.getCalculationCriteria()) {
			Map<String, List> estimationMap = estimationService.getReconnectionFeeEstimation(criteria,
					request.getRequestInfo(), masterMap);
			masterDataService.enrichBillingPeriodForFee(masterMap);
			Calculation calculation = getCalculation(request.getRequestInfo(), criteria, estimationMap, masterMap,
					false, false);
			calculations.add(calculation);
		}
		return calculations;
	}

	public void unsetWaterConnection(List<Calculation> calculation) {
		if (calculation == null || calculation.isEmpty()) {
			return;
		}
		calculation.forEach(cal -> {
			if (cal != null) {
				cal.setWaterConnection(null);
			}
		});
	}

	/**
	 * Add adhoc tax to demand
	 * 
	 * @param adhocTaxReq - Adhox Tax Request Object
	 * @return List of Calculation
	 */
	public List<Calculation> applyAdhocTax(AdhocTaxReq adhocTaxReq) {
		if (adhocTaxReq == null) {
			throw new CustomException("INVALID_REQUEST", "Adhoc tax request cannot be null");
		}
		List<TaxHeadEstimate> estimates = new ArrayList<>();
		String businessService = adhocTaxReq.getBusinessService();
		if (businessService == null || (!businessService.equalsIgnoreCase(SERVICE_FIELD_VALUE_WS)
				&& !businessService.equalsIgnoreCase(ONE_TIME_FEE_SERVICE_FIELD)))
			throw new CustomException("INVALID_BUSINESSSERVICE", "Provide businessService is invalid");

		if (adhocTaxReq.getAdhocpenalty() != null
				&& adhocTaxReq.getAdhocpenalty().compareTo(BigDecimal.ZERO) != 0) {
			String penaltyTaxhead = businessService.equalsIgnoreCase(SERVICE_FIELD_VALUE_WS) ? WS_TIME_ADHOC_PENALTY
					: WS_ADHOC_PENALTY;
			estimates.add(TaxHeadEstimate.builder().taxHeadCode(penaltyTaxhead)
					.estimateAmount(adhocTaxReq.getAdhocpenalty().setScale(2, RoundingMode.CEILING)).build());
		}
		if (adhocTaxReq.getAdhocrebate() != null
				&& adhocTaxReq.getAdhocrebate().compareTo(BigDecimal.ZERO) != 0) {
			String rebateTaxhead = businessService.equalsIgnoreCase(SERVICE_FIELD_VALUE_WS) ? WS_TIME_ADHOC_REBATE
					: WS_ADHOC_REBATE;
			estimates.add(TaxHeadEstimate.builder().taxHeadCode(rebateTaxhead)
					.estimateAmount(adhocTaxReq.getAdhocrebate().setScale(2, RoundingMode.CEILING).negate()).build());
		}

		if (estimates.isEmpty()) {
			return Collections.emptyList();
		}

		String tenantId = adhocTaxReq.getRequestInfo() != null && adhocTaxReq.getRequestInfo().getUserInfo() != null
				? adhocTaxReq.getRequestInfo().getUserInfo().getTenantId()
				: null;
		Calculation calculation = Calculation.builder()
				.tenantId(tenantId)
				.connectionNo(adhocTaxReq.getConsumerCode()).taxHeadEstimates(estimates).build();
		List<Calculation> calculations = Collections.singletonList(calculation);
		return demandService.updateDemandForAdhocTax(adhocTaxReq.getRequestInfo(), calculations, businessService);
	}

	/**
	 * Calculate WaterCess during Disconnection Application final Water charge
	 * calculation
	 *
	 * @param masterMap
	 * @return waterCess - watercess amount
	 */
	private BigDecimal getWaterCessForDisconnection(Map<String, Object> masterMap, BigDecimal finalWaterCharge) {
		BigDecimal waterCess = BigDecimal.ZERO;
		Map<String, JSONArray> timeBasedExemptionMasterMap = new HashMap<>();
		timeBasedExemptionMasterMap.put(GCCalculationConstant.WC_WATER_CESS_MASTER,
				(JSONArray) (masterMap.getOrDefault(GCCalculationConstant.WC_WATER_CESS_MASTER, null)));

		if (timeBasedExemptionMasterMap.get(GCCalculationConstant.WC_WATER_CESS_MASTER) != null) {
			List<Object> waterCessMasterList = timeBasedExemptionMasterMap
					.get(GCCalculationConstant.WC_WATER_CESS_MASTER);

			Map<String, Object> CessMap = mDataService.getApplicableMasterCess(GCCalculationConstant.Assessment_Year,
					waterCessMasterList);
			waterCess = waterCessUtil.calculateWaterCess(finalWaterCharge, CessMap);

		}
		return waterCess;
	}

	static <T> Collection<List<T>> partitionBasedOnSize(List<T> inputList, int size) {
		final AtomicInteger counter = new AtomicInteger(0);
		return inputList.stream().collect(Collectors.groupingBy(s -> counter.getAndIncrement() / size)).values();
	}

	@Override
	public void generateDemandBasedOnTimePeriod(RequestInfo requestInfo) {
		// TODO Auto-generated method stub

	}

}
