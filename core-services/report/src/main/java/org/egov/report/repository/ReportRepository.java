package org.egov.report.repository;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.report.repository.builder.ReportQueryBuilder;
import org.egov.swagger.model.*;
import org.egov.tracer.model.CustomException;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;

import javax.annotation.*;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Repository
public class ReportRepository {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    private NamedParameterJdbcTemplate asyncNamedParameterJdbcTemplate;

    @Autowired
    private ReportQueryBuilder reportQueryBuilder;

    @Value("${max.sql.execution.time.millisec:45000}")
    private Long maxExecutionTime;

    @Value("${report.query.timeout:60}")
    public int queryExecutionTimeout;

    @Value("${report.async.query.timeout:600}")
    public int asyncQueryExecutionTimeout;

    @PostConstruct
    private void init() {
        this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(this.jdbcTemplate);
        jdbcTemplate.setQueryTimeout(queryExecutionTimeout);

        if (this.jdbcTemplate.getDataSource() != null) {
            JdbcTemplate asyncJdbcTemplate = new JdbcTemplate(this.jdbcTemplate.getDataSource());
            asyncJdbcTemplate.setQueryTimeout(asyncQueryExecutionTimeout);
            this.asyncNamedParameterJdbcTemplate = new NamedParameterJdbcTemplate(asyncJdbcTemplate);
        } else {
            this.asyncNamedParameterJdbcTemplate = this.namedParameterJdbcTemplate;
        }
    }

    private Map<String, Object>  getQueryParameters(ReportRequest reportRequest) {
        Map<String, Object> parameters = new HashMap<String, Object>();
        Long userId = reportRequest.getRequestInfo() != null && reportRequest.getRequestInfo().getUserInfo() != null
                ? reportRequest.getRequestInfo().getUserInfo().getId() : null;

        parameters.put("tenantId", reportRequest.getTenantId());
        parameters.put("userId",  userId);
        parameters.put("currentTime",  System.currentTimeMillis());

        if (reportRequest.getSearchParams() != null) {
            for (SearchParam param : reportRequest.getSearchParams()) {
                if (param.getName() != null) {
                    parameters.put(param.getName(), param.getInput());
                }
            }
        }

        Integer limit = resolvePaginationParam(reportRequest, "limit", reportRequest.getLimit(), 1);
        Integer offset = resolvePaginationParam(reportRequest, "offset", reportRequest.getOffset(), 0);
        if (limit != null) {
            parameters.put("reportLimit", limit);
        }
        if (offset != null) {
            parameters.put("reportOffset", offset);
        }

        return parameters;
    }

    /**
     * Resolves limit or offset from top-level ReportRequest fields first, then searchParams.
     */
    public Integer resolvePaginationParam(ReportRequest reportRequest, String paramName, Integer topLevelValue, int minAllowed) {
        Object rawValue = topLevelValue;
        if (rawValue == null && reportRequest.getSearchParams() != null) {
            for (SearchParam param : reportRequest.getSearchParams()) {
                if (param.getName() != null && param.getName().equalsIgnoreCase(paramName)) {
                    rawValue = param.getInput();
                    break;
                }
            }
        }
        if (rawValue == null || StringUtils.isBlank(String.valueOf(rawValue))) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(String.valueOf(rawValue).trim());
            if (parsed < minAllowed) {
                throw new CustomException("INVALID_PAGINATION_PARAM",
                        paramName + " must be >= " + minAllowed + ", got: " + parsed);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new CustomException("INVALID_PAGINATION_PARAM",
                    "Invalid integer value for " + paramName + ": " + rawValue);
        }
    }
    
    private Map<String, Object>  getpdcQueryParameters(PdcRequest reportRequest) {
        Map<String, Object> parameters = new HashMap<String, Object>();
        Long userId = reportRequest.getRequestInfo().getUserInfo() == null ? null : reportRequest.getRequestInfo().getUserInfo().getId();

        parameters.put("tenantid", reportRequest.getTenantId());
        parameters.put("userId",  userId);
        parameters.put("currentTime",  System.currentTimeMillis());

        for (SearchParam param :reportRequest.getSearchParams()) {
            parameters.put(param.getName(), param.getInput());
        }

        return parameters;
    }

    public String getQuery(ReportRequest reportRequest, ReportDefinition reportDefinition, String authToken) {
        return getQuery(reportRequest, reportDefinition, authToken, true);
    }

    public String getQuery(ReportRequest reportRequest, ReportDefinition reportDefinition, String authToken, boolean applyPagination) {
        Map<String, Object> parameters = getQueryParameters(reportRequest);
        String query = substituteOptionalClauses(reportDefinition, parameters);
        Long userId = reportRequest.getRequestInfo() != null && reportRequest.getRequestInfo().getUserInfo() != null
                ? reportRequest.getRequestInfo().getUserInfo().getId() : null;

        Integer limit = applyPagination ? (Integer) parameters.get("reportLimit") : null;
        Integer offset = applyPagination ? (Integer) parameters.get("reportOffset") : null;

        return reportQueryBuilder.buildQuery(reportRequest.getSearchParams(), reportRequest.getTenantId(),
                reportDefinition, query, authToken, userId, limit, offset);
    }

    private String substituteOptionalClauses(ReportDefinition reportDefinition, Map<String, Object> parameters) {
        String query = StringUtils.defaultString(reportDefinition.getQuery());
        if (reportDefinition.getSearchParams() != null) {
            for (SearchColumn param : reportDefinition.getSearchParams()) {
                String value = "";
                if (parameters.containsKey(param.getName())) {
                    value = StringUtils.defaultString(param.getSearchClause());
                }
                query = query.replaceAll("\\$_" + Pattern.quote(param.getName()), Matcher.quoteReplacement(value));
                log.info(query);
            }
        }
        return query;
    }
    
    
    public String getpdcQuery(PdcRequest reportRequest, ReportDefinition reportDefinition, String authToken) {
        Map<String, Object> parameters = getpdcQueryParameters(reportRequest);
        String query = substituteOptionalClauses(reportDefinition, parameters);
        Long userId = reportRequest.getRequestInfo() != null && reportRequest.getRequestInfo().getUserInfo() != null
                ? reportRequest.getRequestInfo().getUserInfo().getId() : null;

        return reportQueryBuilder.buildQuery(reportRequest.getSearchParams(), reportRequest.getTenantId(),
                reportDefinition, query, authToken, userId, null, null);
    }

    public List<Map<String, Object>> getData(ReportRequest reportRequest, ReportDefinition reportDefinition, String authToken) throws CustomException {
        return getData(reportRequest, reportDefinition, authToken, true, false);
    }

    public List<Map<String, Object>> getData(ReportRequest reportRequest, ReportDefinition reportDefinition, String authToken, boolean applyPagination) throws CustomException {
        return getData(reportRequest, reportDefinition, authToken, applyPagination, false);
    }

    public List<Map<String, Object>> getData(ReportRequest reportRequest, ReportDefinition reportDefinition,
                                             String authToken, boolean applyPagination, boolean useAsyncTimeout) throws CustomException {
        String query = getQuery(reportRequest, reportDefinition, authToken, applyPagination);
        Map<String, Object> parameters = getQueryParameters(reportRequest);
        MapSqlParameterSource params = new MapSqlParameterSource(parameters);
        NamedParameterJdbcTemplate templateToUse = (useAsyncTimeout && asyncNamedParameterJdbcTemplate != null)
                ? asyncNamedParameterJdbcTemplate
                : namedParameterJdbcTemplate;
        int effectiveTimeout = useAsyncTimeout ? asyncQueryExecutionTimeout : queryExecutionTimeout;
        log.info("final query:" + query);

        return executeTimedQuery(query, effectiveTimeout, () -> {
            List<Map<String, Object>> maps = templateToUse.queryForList(query, params);
            // convert 'abc, xyz' -> ['abc','xyz'] to allow decryptions of each entity
            convertStringArraystoListForEncryption(maps, reportDefinition.getSourceColumns());
            return maps;
        });
    }

    /**
     * Executes a COUNT(*) over the exact same SELECT query built for the ReportDefinition
     * without LIMIT/OFFSET pagination.
     */
    public Long getTotalCount(ReportRequest reportRequest, ReportDefinition reportDefinition, String authToken) throws CustomException {
        String baseSelectQuery = getQuery(reportRequest, reportDefinition, authToken, false);
        String sanitizedQuery = StringUtils.defaultString(baseSelectQuery).trim().replaceAll(";+$", "");
        String countQuery = "SELECT COUNT(*) FROM (" + sanitizedQuery + ") AS report_count";

        Map<String, Object> parameters = getQueryParameters(reportRequest);
        MapSqlParameterSource params = new MapSqlParameterSource(parameters);
        log.info("final count query:" + countQuery);

        Long count = executeTimedQuery(countQuery, queryExecutionTimeout, () ->
                namedParameterJdbcTemplate.queryForObject(countQuery, params, Long.class));
        return count != null ? count : 0L;
    }

    private <T> T executeTimedQuery(String query, int timeoutSeconds, Supplier<T> queryAction) {
        long startTime = System.currentTimeMillis();
        try {
            T result = queryAction.get();
            long totalExecutionTime = System.currentTimeMillis() - startTime;
            log.info("total query execution time taken in milliseconds:" + totalExecutionTime);
            if (totalExecutionTime > maxExecutionTime) {
                log.error("Sql query is taking time query:" + query);
            }
            return result;
        } catch (DataAccessResourceFailureException ex) {
            log.error("Query Execution Failed Due To Timeout/Resource Failure: ", ex);
            PSQLException cause = ex.getCause() instanceof PSQLException ? (PSQLException) ex.getCause() : null;
            if (cause != null && "57014".equals(cause.getSQLState())) {
                throw new CustomException("QUERY_EXECUTION_TIMEOUT",
                        "Query failed, as it took more than: " + timeoutSeconds + " seconds to execute");
            }
            throw new CustomException("QUERY_EXEC_ERROR", "Error while executing report query. Please try again later.");
        } catch (Exception e) {
            log.error("Query Execution Failed: ", e);
            throw new CustomException("QUERY_EXEC_ERROR", "Error while executing report query. Please try again later.");
        }
    }

    public List<Map<String, Object>> getpdcData(PdcRequest reportRequest, ReportDefinition reportDefinition, String authToken) throws CustomException {

        Long startTime = new Date().getTime();
        List<Map<String, Object>> maps = null;

        String query = getpdcQuery(reportRequest, reportDefinition, authToken);
        Map<String, Object> parameters = getpdcQueryParameters(reportRequest);

        MapSqlParameterSource params =  new MapSqlParameterSource(parameters);
        log.info("final query:" + query);
        try {

            maps = namedParameterJdbcTemplate.queryForList(query, params);
            // convert 'abc, xyz' -> ['abc','xyz'] to allow decryptions of each entity
            convertStringArraystoListForEncryption(maps, reportDefinition.getSourceColumns());
        } catch (DataAccessResourceFailureException ex) {
            log.error("Query Execution Failed Due To Timeout/Resource Failure: ", ex);
            PSQLException cause = ex.getCause() instanceof PSQLException ? (PSQLException) ex.getCause() : null;
            if (cause != null && "57014".equals(cause.getSQLState())) {
                throw new CustomException("QUERY_EXECUTION_TIMEOUT", "Query failed, as it took more than: " + (queryExecutionTimeout) + " seconds to execute");
            }
            throw new CustomException("QUERY_EXEC_ERROR", "Error while executing report query. Please try again later.");
        } catch (Exception e) {
            log.error("Query Execution Failed: ", e);
            throw new CustomException("QUERY_EXEC_ERROR", "Error while executing report query. Please try again later.");
        }

        Long endTime = new Date().getTime();
        Long totalExecutionTime = endTime - startTime;
        log.info("total query execution time taken in millisecount:" + totalExecutionTime);
        if (endTime - startTime > maxExecutionTime)
            log.error("Sql query is taking time query:" + query);
        return maps;
    }


    private void convertStringArraystoListForEncryption(List<Map<String, Object>> maps, List<SourceColumn> columns) {
        HashSet<String> arrayColumns = new HashSet<>();
        for (SourceColumn sourceColumn : columns) {
            if (sourceColumn.getType().toString().equals("stringarray")) {
                arrayColumns.add(sourceColumn.getName());
            }
        }
        for (Map<String, Object> fieldValueMap : maps) {
            for (String key : fieldValueMap.keySet()) {
                if (arrayColumns.contains(key)) {
                    if (fieldValueMap.get(key) == null)
                        continue;
                    String values[] = String.valueOf(fieldValueMap.get(key)).split(",");
                    List<String> valueList = Arrays.asList(values).stream().map(value -> value.trim()).collect(Collectors.toList());
                    fieldValueMap.put(key, valueList);
                }
            }
        }
    }
}
