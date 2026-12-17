package org.egov.rl.services.repository.builder;

import java.util.List;

import org.egov.rl.services.config.RentLeaseConfiguration;
import org.egov.rl.services.models.AreaSearchCriteria;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Component
public class AreaQueryBuilder {

	@Autowired
	private RentLeaseConfiguration config;

	private static final String BASE_QUERY =
			"SELECT id, tenant_id, code, name, is_active, additional_details, "
			+ "created_time, created_by, lastmodified_time, lastmodified_by "
			+ "FROM eg_rl_area ";

	public String getAreaSearchQuery(AreaSearchCriteria criteria, List<Object> preparedStmtList) {
		StringBuilder query = new StringBuilder(BASE_QUERY);

		if (criteria != null) {
			if (StringUtils.hasText(criteria.getTenantId())) {
				addClause(query, preparedStmtList);
				query.append(" tenant_id = ? ");
				preparedStmtList.add(criteria.getTenantId().trim());
			}
			if (!CollectionUtils.isEmpty(criteria.getCodes())) {
				addClause(query, preparedStmtList);
				query.append(" code IN (").append(createPlaceholders(criteria.getCodes().size())).append(") ");
				for (String code : criteria.getCodes()) {
					preparedStmtList.add(code);
				}
			}
			if (StringUtils.hasText(criteria.getName())) {
				addClause(query, preparedStmtList);
				query.append(" LOWER(name) LIKE ? ");
				preparedStmtList.add("%" + criteria.getName().trim().toLowerCase() + "%");
			}
			if (criteria.getIsActive() != null) {
				addClause(query, preparedStmtList);
				query.append(" is_active = ? ");
				preparedStmtList.add(criteria.getIsActive());
			}
		}

		long defaultLimit = config != null && config.getDefaultLimit() != null ? config.getDefaultLimit() : 50L;
		long maxLimit = config != null && config.getMaxSearchLimit() != null ? config.getMaxSearchLimit() : 5000L;
		long defaultOffset = config != null && config.getDefaultOffset() != null ? config.getDefaultOffset() : 0L;

		long limit = (criteria != null && criteria.getLimit() != null && criteria.getLimit() > 0)
				? Math.min(criteria.getLimit(), maxLimit)
				: defaultLimit;
		long offset = (criteria != null && criteria.getOffset() != null && criteria.getOffset() >= 0)
				? criteria.getOffset()
				: defaultOffset;

		query.append(" ORDER BY name ASC, code ASC LIMIT ? OFFSET ? ");
		preparedStmtList.add(limit);
		preparedStmtList.add(offset);

		return query.toString();
	}

	private void addClause(StringBuilder query, List<Object> params) {
		query.append(params.isEmpty() ? " WHERE " : " AND ");
	}

	private String createPlaceholders(int count) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < count; i++) {
			if (i > 0) {
				sb.append(", ");
			}
			sb.append("?");
		}
		return sb.toString();
	}
}
