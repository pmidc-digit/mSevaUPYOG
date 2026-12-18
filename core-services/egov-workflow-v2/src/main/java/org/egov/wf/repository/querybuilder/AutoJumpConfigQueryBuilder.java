package org.egov.wf.repository.querybuilder;

import org.egov.wf.web.models.AutoJumpConfigSearchCriteria;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.util.List;

@Component
public class AutoJumpConfigQueryBuilder {

    private static final String BASE_QUERY =
            "SELECT * FROM eg_obpas_auto_jump_config ";

    private static final String ORDER_BY_CLAUSE = " ORDER BY last_modified_date DESC ";

    public String getSearchQuery(AutoJumpConfigSearchCriteria criteria, List<Object> preparedStmtList) {
        StringBuilder query = new StringBuilder(BASE_QUERY);

        if (!CollectionUtils.isEmpty(criteria.getIds())) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" id IN (").append(createQuery(criteria.getIds().size())).append(")");
            preparedStmtList.addAll(criteria.getIds());
        }

        if (!ObjectUtils.isEmpty(criteria.getTenantId())) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" tenantid = ? ");
            preparedStmtList.add(criteria.getTenantId());
        }

        if (!ObjectUtils.isEmpty(criteria.getRoleCode())) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" role_code = ? ");
            preparedStmtList.add(criteria.getRoleCode());
        }

        if (!ObjectUtils.isEmpty(criteria.getCategory())) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" category = ? ");
            preparedStmtList.add(criteria.getCategory());
        }

        if (!ObjectUtils.isEmpty(criteria.getSubcategory())) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" subcategory = ? ");
            preparedStmtList.add(criteria.getSubcategory());
        }

        if (!ObjectUtils.isEmpty(criteria.getModule())) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" module = ? ");
            preparedStmtList.add(criteria.getModule());
        }

        if (criteria.getIsActive() != null) {
            addClauseIfRequired(query, preparedStmtList);
            query.append(" isactive = ? ");
            preparedStmtList.add(criteria.getIsActive());
        }

        query.append(ORDER_BY_CLAUSE);

        if (criteria.getLimit() != null && criteria.getLimit() > 0) {
            query.append(" LIMIT ? ");
            preparedStmtList.add(criteria.getLimit());
        }

        if (criteria.getOffset() != null && criteria.getOffset() >= 0) {
            query.append(" OFFSET ? ");
            preparedStmtList.add(criteria.getOffset());
        }

        return query.toString();
    }

    private void addClauseIfRequired(StringBuilder query, List<Object> preparedStmtList) {
        if (preparedStmtList.isEmpty()) {
            query.append(" WHERE ");
        } else {
            query.append(" AND ");
        }
    }

    private String createQuery(int size) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < size; i++) {
            builder.append("?");
            if (i != size - 1) {
                builder.append(",");
            }
        }
        return builder.toString();
    }
}
