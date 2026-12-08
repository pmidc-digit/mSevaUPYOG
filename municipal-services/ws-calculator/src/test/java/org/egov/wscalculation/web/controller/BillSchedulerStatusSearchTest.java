package org.egov.wscalculation.web.controller;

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
import org.egov.wscalculation.repository.WSCalculationDao;
import org.egov.wscalculation.repository.builder.WSCalculatorQueryBuilder;
import org.egov.wscalculation.repository.rowmapper.BillSchedulerStatusSummaryRowMapper;
import org.egov.wscalculation.service.BillGeneratorService;
import org.egov.wscalculation.util.ResponseInfoFactory;
import org.egov.wscalculation.web.models.BillSchedulerStatusResponse;
import org.egov.wscalculation.web.models.BillSchedulerStatusSearchCriteria;
import org.egov.wscalculation.web.models.BillSchedulerStatusSummary;
import org.egov.wscalculation.web.models.BillStatus;
import org.egov.wscalculation.web.models.RequestInfoWrapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class BillSchedulerStatusSearchTest {

	@Test
	void testQueryBuilderDefaultsToLatestTenAndAppliesFilters() {
		WSCalculatorQueryBuilder queryBuilder = new WSCalculatorQueryBuilder();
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

		assertTrue(sql.contains("FROM (SELECT * FROM eg_ws_scheduler s"));
		assertTrue(sql.contains("LEFT JOIN eg_ws_bill_scheduler_connection_status cs ON cs.eg_ws_scheduler_id = sched.id"));
		assertTrue(sql.contains("ORDER BY s.createdtime DESC NULLS LAST LIMIT ?"));
		assertFalse(sql.contains("INNER JOIN eg_bndry_mohalla"));
		assertEquals(9, params.size());
		assertEquals(10, params.get(params.size() - 1));
	}

	@Test
	void testQueryBuilderCapsLimitAtHundredAndHandlesNullCriteria() {
		WSCalculatorQueryBuilder queryBuilder = new WSCalculatorQueryBuilder();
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
		when(rs.getObject("total_connections")).thenReturn(120L);
		when(rs.getObject("success_count")).thenReturn(115L);
		when(rs.getObject("failure_count")).thenReturn(3L);
		when(rs.getObject("initiated_count")).thenReturn(2L);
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
		assertEquals(120L, item.getTotalConnections());
		assertEquals(115L, item.getSuccessCount());
		assertEquals(3L, item.getFailureCount());
		assertEquals(2L, item.getInitiatedCount());
		assertNull(item.getLastConnectionUpdatedTime());
		assertEquals("user-1", item.getAuditDetails().getCreatedBy());
	}

	@Test
	void testControllerReturnsSummariesWithOrWithoutRequestInfo() {
		BillGeneratorService service = mock(BillGeneratorService.class);
		WSCalculationDao dao = mock(WSCalculationDao.class);
		ResponseInfoFactory factory = new ResponseInfoFactory();
		BillGeneratorController controller = BillGeneratorController.builder()
				.billGeneratorService(service)
				.waterCalculatorDao(dao)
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

		RequestInfoWrapper wrapper = new RequestInfoWrapper(RequestInfo.builder().apiId("ws").build());
		ResponseEntity<BillSchedulerStatusResponse> response = controller.billSchedulerStatusSearch(wrapper, criteria);
		assertEquals(HttpStatus.OK, response.getStatusCode());
		assertEquals(1, response.getBody().getBillSchedulerStatuses().size());
		assertEquals("ws", response.getBody().getResponseInfo().getApiId());

		ResponseEntity<BillSchedulerStatusResponse> noBodyResponse = controller.billSchedulerStatusSearch(null, criteria);
		assertEquals(HttpStatus.OK, noBodyResponse.getStatusCode());
		assertEquals("successful", noBodyResponse.getBody().getResponseInfo().getStatus());
	}
}
