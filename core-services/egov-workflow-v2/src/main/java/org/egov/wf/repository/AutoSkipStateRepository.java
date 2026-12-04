package org.egov.wf.repository;

import lombok.extern.slf4j.Slf4j;
import org.egov.wf.repository.querybuilder.AutoSkipStateQueryBuilder;
import org.egov.wf.repository.rowmapper.AutoSkipStateRowMapper;
import org.egov.wf.web.models.AutoSkipState;
import org.egov.wf.web.models.AutoSkipStateSearchCriteria;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Repository
public class AutoSkipStateRepository {

    private final AutoSkipStateQueryBuilder queryBuilder;
    private final AutoSkipStateRowMapper rowMapper;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public AutoSkipStateRepository(AutoSkipStateQueryBuilder queryBuilder,
                                   AutoSkipStateRowMapper rowMapper,
                                   JdbcTemplate jdbcTemplate) {
        this.queryBuilder = queryBuilder;
        this.rowMapper = rowMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Searches AutoSkipState records based on the provided criteria.
     * DB writes are handled exclusively by the egov-persister via Kafka.
     *
     * @param criteria Search criteria covering all non-audit columns
     * @return List of matching AutoSkipState records
     */
    public List<AutoSkipState> search(AutoSkipStateSearchCriteria criteria) {
        List<Object> preparedStmtList = new ArrayList<>();
        String query = queryBuilder.getSearchQuery(criteria, preparedStmtList);
        log.info("AutoSkipState search query: {}", query);
        return jdbcTemplate.query(query, preparedStmtList.toArray(), rowMapper);
    }

    /**
     * Checks whether a record already exists for the given
     * tenantId + businessService + state combination.
     * Used during create validation to enforce uniqueness.
     *
     * @param tenantId        Tenant identifier
     * @param businessService Business service code
     * @param state           Workflow state name
     * @return true if a duplicate record exists, false otherwise
     */
    public boolean existsByTenantBusinessServiceModuleAndState(String tenantId,
                                                          String businessService,
                                                          String module,
                                                          String state) {
        AutoSkipStateSearchCriteria criteria = AutoSkipStateSearchCriteria.builder()
                .tenantId(tenantId)
                .businessServices(Collections.singletonList(businessService))
                .modules(Collections.singletonList(module))
                .states(Collections.singletonList(state))
                .build();

        List<Object> preparedStmtList = new ArrayList<>();
        String query = queryBuilder.getSearchQuery(criteria, preparedStmtList);
        log.info("AutoSkipState duplicate check query: {}", query);
        List<AutoSkipState> results = jdbcTemplate.query(query, preparedStmtList.toArray(), rowMapper);
        return !results.isEmpty();
    }
}
