package org.egov.swcalculation.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.egov.common.contract.request.RequestInfo;
import org.egov.swcalculation.repository.SewerageCalculatorDao;
import org.egov.swcalculation.repository.builder.SWCalculatorQueryBuilder;
import org.egov.swcalculation.repository.rowMapper.BillSchedulerStatusSummaryRowMapper;
import org.egov.swcalculation.service.BillGeneratorService;
import org.egov.swcalculation.util.ResponseInfoFactory;
import org.egov.swcalculation.validator.BillGenerationValidator;
import org.egov.swcalculation.web.models.BillSchedulerStatusResponse;
import org.egov.swcalculation.web.models.BillSchedulerStatusSearchCriteria;
import org.egov.swcalculation.web.models.BillSchedulerStatusSummary;
import org.egov.swcalculation.web.models.BillStatus;
import org.egov.swcalculation.web.models.RequestInfoWrapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class BillSchedulerStatusSearchTest {

	@Test
	void testQueryBuilderDefaultsToLatestTenAndAppliesFilters() {
		SWCalculatorQueryBuilder queryBuilder = new SWCalculatorQueryBuilder();
		List<Object> params = new ArrayList<>();
		BillSchedulerStatusSearchCriteria criteria = BillSchedulerStatusSearchCriteria.builder()
				.tenantId("pb.gidderbaha")
				.schedulerId("9163dc02-f085-4afd-ace7-4631bd32156d")
				.locality("LOC1")
				.group("GRP1")
				.status("COMPLETED")
				.batch("BLK1")
				.billingcycleStartdate(1000L)
				.billingcycleEnddate(2000L)
				.build();

		String sql = queryBuilder.getBillSchedulerStatusSummaryQuery(criteria, params);

		assertTrue(sql.contains("FROM (SELECT * FROM eg_sw_scheduler s"));
		assertTrue(sql.contains("LEFT JOIN eg_sw_bill_scheduler_connection_status cs ON cs.eg_sw_scheduler_id = sched.id"));
		assertTrue(sql.contains("ORDER BY s.createdtime DESC NULLS LAST LIMIT ?"));
		assertFalse(sql.contains("INNER JOIN eg_bndry_mohalla"));
		assertEquals(9, params.size());
		assertEquals(10, params.get(params.size() - 1));
	}

	@Test
	void testQueryBuilderCapsLimitAtHundredAndHandlesNullCriteria() {
		SWCalculatorQueryBuilder queryBuilder = new SWCalculatorQueryBuilder();
		List<Object> defaultParams = new ArrayList<>();
		queryBuilder.getBillSchedulerStatusSummaryQuery(null, defaultParams);
		assertEquals(Collections.singletonList(10), defaultParams);

		List<Object> cappedParams = new ArrayList<>();
		queryBuilder.getBillSchedulerStatusSummaryQuery(
				BillSchedulerStatusSearchCriteria.builder().limit(500).build(), cappedParams);
		assertEquals(Collections.singletonList(100), cappedParams);
	}

	@Test
	void testRowMapperExtractsCountsAndNullableTimestamps() throws Exception {
		BillSchedulerStatusSummaryRowMapper rowMapper = new BillSchedulerStatusSummaryRowMapper();
		ResultSet rs = mock(ResultSet.class);
		when(rs.next()).thenReturn(true, false);
		when(rs.getString("id")).thenReturn("9163dc02-f085-4afd-ace7-4631bd32156d");
		when(rs.getString("tenantid")).thenReturn("pb.gidderbaha");
		when(rs.getString("locality")).thenReturn("LOC1");
		when(rs.getString("groups")).thenReturn("GRP1");
		when(rs.getString("transactiontype")).thenReturn("Bill Generation");
		when(rs.getString("status")).thenReturn("COMPLETED");
		when(rs.getObject("billingcyclestartdate")).thenReturn(1700000000000L);
		when(rs.getObject("billingcycleenddate")).thenReturn(1702592000000L);
		when(rs.getObject("total_connections")).thenReturn(80L);
		when(rs.getObject("success_count")).thenReturn(75L);
		when(rs.getObject("failure_count")).thenReturn(5L);
		when(rs.getObject("initiated_count")).thenReturn(0L);
		when(rs.getObject("last_connection_updated_time")).thenReturn(null);
		when(rs.getString("createdby")).thenReturn("user-1");
		when(rs.getObject("createdtime")).thenReturn(1702600000000L);
		when(rs.getString("lastmodifiedby")).thenReturn("user-1");
		when(rs.getObject("lastmodifiedtime")).thenReturn(1702600500000L);

		List<BillSchedulerStatusSummary> results = rowMapper.extractData(rs);

		assertNotNull(results);
		assertEquals(1, results.size());
		BillSchedulerStatusSummary item = results.get(0);
		assertEquals("pb.gidderbaha", item.getTenantId());
		assertEquals(BillStatus.COMPLETED, item.getStatus());
		assertEquals(80L, item.getTotalConnections());
		assertEquals(75L, item.getSuccessCount());
		assertEquals(5L, item.getFailureCount());
		assertEquals(0L, item.getInitiatedCount());
		assertNull(item.getLastConnectionUpdatedTime());
		assertEquals("user-1", item.getAuditDetails().getCreatedBy());
	}

	@Test
	void testControllerReturnsSummariesWithOrWithoutRequestInfo() {
		BillGeneratorService service = mock(BillGeneratorService.class);
		SewerageCalculatorDao dao = mock(SewerageCalculatorDao.class);
		BillGenerationValidator validator = mock(BillGenerationValidator.class);
		ResponseInfoFactory factory = new ResponseInfoFactory();
		BillGeneratorController controller = BillGeneratorController.builder()
				.billGeneratorService(service)
				.sewerageCalculatorDao(dao)
				.billGenerationValidator(validator)
				.responseInfoFactory(factory)
				.build();

		BillSchedulerStatusSearchCriteria criteria = BillSchedulerStatusSearchCriteria.builder()
				.tenantId("pb.gidderbaha")
				.build();
		BillSchedulerStatusSummary summary = BillSchedulerStatusSummary.builder()
				.id("9163dc02-f085-4afd-ace7-4631bd32156d")
				.tenantId("pb.gidderbaha")
				.totalConnections(50L)
				.successCount(48L)
				.failureCount(2L)
				.initiatedCount(0L)
				.build();
		when(service.getBillSchedulerStatusSummary(criteria)).thenReturn(Collections.singletonList(summary));

		RequestInfoWrapper wrapper = new RequestInfoWrapper(RequestInfo.builder().apiId("sw").build());
		ResponseEntity<BillSchedulerStatusResponse> response = controller.billSchedulerStatusSearch(wrapper, criteria);
		assertEquals(HttpStatus.OK, response.getStatusCode());
		assertEquals(1, response.getBody().getBillSchedulerStatuses().size());
		assertEquals("sw", response.getBody().getResponseInfo().getApiId());

		ResponseEntity<BillSchedulerStatusResponse> noBodyResponse = controller.billSchedulerStatusSearch(null, criteria);
		assertEquals(HttpStatus.OK, noBodyResponse.getStatusCode());
		assertEquals("successful", noBodyResponse.getBody().getResponseInfo().getStatus());
	}
}
