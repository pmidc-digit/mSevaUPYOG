package org.egov.wf.repository.querybuilder;

import org.egov.wf.web.models.AutoSkipStateSearchCriteria;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;

@Component
public class AutoSkipStateQueryBuilder {

    private static final String BASE_SELECT_QUERY =
            "SELECT id, tenantid, business_service, module, state, isactive, " +
            "created_by, created_date, last_modified_by, last_modified_date, comment " +
            "FROM eg_wf_auto_skip_state ";

    /**
     * Builds a dynamic SELECT query based on the provided search criteria.
     * Filters are applied for all non-audit columns that are non-null / non-empty.
     *
     * @param criteria         The search criteria object
     * @param preparedStmtList Accumulates bind parameters in order
     * @return Parameterized SQL query string
     */
    public String getSearchQuery(AutoSkipStateSearchCriteria criteria, List<Object> preparedStmtList) {
        StringBuilder builder = new StringBuilder(BASE_SELECT_QUERY);

        // Filter by list of ids
        if (!CollectionUtils.isEmpty(criteria.getIds())) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" id IN (").append(createQuery(criteria.getIds())).append(")");
            preparedStmtList.addAll(criteria.getIds());
        }

        // Filter by tenantId (exact match)
        if (!StringUtils.isEmpty(criteria.getTenantId())) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" tenantid = ? ");
            preparedStmtList.add(criteria.getTenantId());
        }

        // Filter by list of business services
        if (!CollectionUtils.isEmpty(criteria.getBusinessServices())) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" business_service IN (").append(createQuery(criteria.getBusinessServices())).append(")");
            preparedStmtList.addAll(criteria.getBusinessServices());
        }

        // Filter by list of modules
        if (!CollectionUtils.isEmpty(criteria.getModules())) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" module IN (").append(createQuery(criteria.getModules())).append(")");
            preparedStmtList.addAll(criteria.getModules());
        }

        // Filter by list of states
        if (!CollectionUtils.isEmpty(criteria.getStates())) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" state IN (").append(createQuery(criteria.getStates())).append(")");
            preparedStmtList.addAll(criteria.getStates());
        }

        // Filter by isActive flag
        if (criteria.getIsActive() != null) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" isactive = ? ");
            preparedStmtList.add(criteria.getIsActive());
        }

        // Filter by comment (partial case-insensitive match)
        if (!StringUtils.isEmpty(criteria.getComment())) {
            addClauseIfRequired(preparedStmtList, builder);
            builder.append(" comment ILIKE ? ");
            preparedStmtList.add("%" + criteria.getComment() + "%");
        }

        return builder.toString();
    }

    private String createQuery(List<String> ids) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            builder.append("?");
            if (i != ids.size() - 1) builder.append(", ");
        }
        return builder.toString();
    }

    private void addClauseIfRequired(List<Object> values, StringBuilder queryString) {
        if (values.isEmpty())
            queryString.append(" WHERE ");
        else
            queryString.append(" AND ");
    }
}
