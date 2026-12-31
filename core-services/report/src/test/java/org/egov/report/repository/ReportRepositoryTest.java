package org.egov.report.repository;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.report.repository.builder.ReportQueryBuilder;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.ReportRequest;
import org.egov.swagger.model.SearchColumn;
import org.egov.swagger.model.SearchParam;
import org.egov.tracer.model.CustomException;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class ReportRepositoryTest {

    private ReportRepository reportRepository;
    private NamedParameterJdbcTemplate namedParameterJdbcTemplate;
    private ReportQueryBuilder reportQueryBuilder;

    @Before
    public void setUp() {
        reportRepository = new ReportRepository();
        reportQueryBuilder = new ReportQueryBuilder();
        ReflectionTestUtils.setField(reportQueryBuilder, "isSearchEnabled", false);
        ReflectionTestUtils.setField(reportQueryBuilder, "timezone", "UTC");

        namedParameterJdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        ReflectionTestUtils.setField(reportRepository, "reportQueryBuilder", reportQueryBuilder);
        ReflectionTestUtils.setField(reportRepository, "jdbcTemplate", jdbcTemplate);
        ReflectionTestUtils.setField(reportRepository, "namedParameterJdbcTemplate", namedParameterJdbcTemplate);
        ReflectionTestUtils.setField(reportRepository, "maxExecutionTime", 45000L);
        ReflectionTestUtils.setField(reportRepository, "queryExecutionTimeout", 60);
    }

    private ReportDefinition sampleDefinition() {
        ReportDefinition def = new ReportDefinition();
        def.setModuleName("PT");
        def.setReportName("AssessmentReport");
        def.setQuery("SELECT id, name FROM pt_assessments WHERE tenantid = $tenantid $_status;");
        def.setOrderByQuery("ORDER BY id DESC");

        SearchColumn statusCol = new SearchColumn();
        statusCol.setName("status");
        statusCol.setSearchClause("AND status = $status");
        def.setSearchParams(Collections.singletonList(statusCol));
        return def;
    }

    private ReportRequest baseRequest() {
        ReportRequest req = new ReportRequest();
        req.setTenantId("pb.amritsar");
        req.setReportName("AssessmentReport");
        RequestInfo ri = new RequestInfo();
        User user = User.builder().id(101L).uuid("u-1").build();
        ri.setUserInfo(user);
        req.setRequestInfo(ri);
        req.setSearchParams(Collections.emptyList());
        return req;
    }

    @Test
    public void testGetQueryWithoutLimitAndOffsetDoesNotAppendPagination() {
        ReportDefinition def = sampleDefinition();
        String sql = reportRepository.getQuery(baseRequest(), def, "auth-1");

        assertFalse(sql.toUpperCase().contains("LIMIT"));
        assertFalse(sql.toUpperCase().contains("OFFSET"));
        assertTrue(sql.contains("ORDER BY id DESC"));
        // Verify original definition query was not mutated
        assertTrue(def.getQuery().contains("$_status"));
    }

    @Test
    public void testGetQueryWithTopLevelLimitAndOffset() {
        ReportDefinition def = sampleDefinition();
        ReportRequest req = baseRequest();
        req.setLimit(25);
        req.setOffset(50);

        String sql = reportRepository.getQuery(req, def, "auth-1");

        assertTrue(sql.endsWith("ORDER BY id DESC LIMIT :reportLimit OFFSET :reportOffset"));
    }

    @Test
    public void testGetQueryWithSearchParamsLimitAndOffset() {
        ReportDefinition def = sampleDefinition();
        ReportRequest req = baseRequest();

        SearchParam limitParam = new SearchParam();
        limitParam.setName("limit");
        limitParam.setInput("10");

        SearchParam offsetParam = new SearchParam();
        offsetParam.setName("offset");
        offsetParam.setInput(20);

        req.setSearchParams(Arrays.asList(limitParam, offsetParam));

        String sql = reportRepository.getQuery(req, def, "auth-1");

        assertTrue(sql.endsWith("ORDER BY id DESC LIMIT :reportLimit OFFSET :reportOffset"));
    }

    @Test(expected = CustomException.class)
    public void testGetQueryRejectsInvalidLimit() {
        ReportDefinition def = sampleDefinition();
        ReportRequest req = baseRequest();
        req.setLimit(0);
        reportRepository.getQuery(req, def, "auth-1");
    }

    @Test
    public void testDoesNotMutateDefinitionQueryAcrossRepeatedCalls() {
        ReportDefinition def = sampleDefinition();

        ReportRequest reqWithoutStatus = baseRequest();
        String sql1 = reportRepository.getQuery(reqWithoutStatus, def, "auth-1");
        assertFalse(sql1.contains("status = :status"));

        ReportRequest reqWithStatus = baseRequest();
        SearchParam status = new SearchParam();
        status.setName("status");
        status.setInput("ACTIVE");
        reqWithStatus.setSearchParams(Collections.singletonList(status));

        String sql2 = reportRepository.getQuery(reqWithStatus, def, "auth-1");
        assertTrue(sql2.contains("AND status = :status"));
    }

    @Test
    public void testGetTotalCountRunsCountOverSameQueryWithoutPagination() {
        ReportDefinition def = sampleDefinition();
        ReportRequest req = baseRequest();
        req.setLimit(10);
        req.setOffset(20);

        when(namedParameterJdbcTemplate.queryForObject(any(String.class), any(MapSqlParameterSource.class), eq(Long.class)))
                .thenReturn(42L);

        Long count = reportRepository.getTotalCount(req, def, "auth-1");

        assertEquals(Long.valueOf(42L), count);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(namedParameterJdbcTemplate).queryForObject(sqlCaptor.capture(), any(MapSqlParameterSource.class), eq(Long.class));

        String executedSql = sqlCaptor.getValue();
        assertTrue(executedSql.startsWith("SELECT COUNT(*) FROM (SELECT id, name FROM pt_assessments WHERE tenantid = :tenantId"));
        assertTrue(executedSql.endsWith(") AS report_count"));
        assertFalse(executedSql.toUpperCase().contains("LIMIT :REPORTLIMIT"));
        assertFalse(executedSql.toUpperCase().contains("OFFSET :REPORTOFFSET"));
    }

    @Test
    public void testGetDataDoesNotExposeSqlOnQueryFailure() {
        ReportDefinition def = sampleDefinition();
        ReportRequest req = baseRequest();

        when(namedParameterJdbcTemplate.queryForList(any(String.class), any(MapSqlParameterSource.class)))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException(
                        "PreparedStatementCallback; SQL [SELECT id, name FROM pt_assessments]; ERROR: canceling statement due to conflict with recovery"));

        try {
            reportRepository.getData(req, def, "auth-1");
            org.junit.Assert.fail("Expected CustomException");
        } catch (CustomException ex) {
            assertEquals("QUERY_EXEC_ERROR", ex.getCode());
            assertFalse(ex.getMessage().contains("SELECT"));
            assertFalse(ex.getMessage().contains("pt_assessments"));
            assertFalse(ex.getMessage().contains("PSQLException"));
            assertFalse(ex.getMessage().contains("conflict with recovery"));
        }
    }
}
