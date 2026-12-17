package org.egov.rl.services.repository.builder;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.egov.rl.services.config.RentLeaseConfiguration;
import org.egov.rl.services.models.PropertySearchCriteria;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Component
public class PropertyQueryBuilder {

	@Autowired
	private RentLeaseConfiguration config;

	private static final String CTE_PREFIX =
			"WITH target_properties AS ( SELECT p.id FROM eg_rl_property p ";

	private static final String OUTER_SELECT =
			"SELECT p.id, p.property_id, p.tenant_id, p.property_name, p.allotment_type, "
			+ "p.property_size_or_area, p.address, p.area_code, p.latitude, p.longitude, "
			+ "p.property_image, p.base_rent, p.security_deposit, p.type, p.fees_period_cycle, "
			+ "p.penalty_type, p.penalty_rate, p.penalty_flat_amount, p.is_active, "
			+ "p.additional_details, p.created_time, p.created_by, p.lastmodified_time, p.lastmodified_by, "
			+ "rp.id AS rp_id, rp.from_period AS rp_from_period, rp.to_period AS rp_to_period, rp.rent AS rp_rent "
			+ "FROM target_properties tp "
			+ "INNER JOIN eg_rl_property p ON p.id = tp.id "
			+ "LEFT JOIN eg_rl_property_rent_period rp ON rp.property_pk_id = p.id AND rp.active = true "
			+ "ORDER BY p.property_id ASC, rp.from_period ASC";

	public String getPropertySearchQuery(PropertySearchCriteria criteria, List<Object> preparedStmtList) {
		StringBuilder whereClause = new StringBuilder();

		if (criteria != null) {
			if (StringUtils.hasText(criteria.getTenantId())) {
				addClause(whereClause, preparedStmtList);
				whereClause.append(" p.tenant_id = ? ");
				preparedStmtList.add(criteria.getTenantId().trim());
			}

			Set<String> propertyIds = new LinkedHashSet<>();
			if (!CollectionUtils.isEmpty(criteria.getPropertyIds())) {
				for (String id : criteria.getPropertyIds()) {
					if (StringUtils.hasText(id)) {
						propertyIds.add(id.trim());
					}
				}
			}
			if (StringUtils.hasText(criteria.getPropertyId())) {
				propertyIds.add(criteria.getPropertyId().trim());
			}
			if (!propertyIds.isEmpty()) {
				addClause(whereClause, preparedStmtList);
				whereClause.append(" p.property_id IN (").append(createPlaceholders(propertyIds.size())).append(") ");
				preparedStmtList.addAll(propertyIds);
			}

			Set<String> areaCodes = new LinkedHashSet<>();
			if (!CollectionUtils.isEmpty(criteria.getAreaCodes())) {
				for (String code : criteria.getAreaCodes()) {
					if (StringUtils.hasText(code)) {
						areaCodes.add(code.trim());
					}
				}
			}
			if (StringUtils.hasText(criteria.getAreaCode())) {
				areaCodes.add(criteria.getAreaCode().trim());
			}
			if (!areaCodes.isEmpty()) {
				addClause(whereClause, preparedStmtList);
				whereClause.append(" p.area_code IN (").append(createPlaceholders(areaCodes.size())).append(") ");
				preparedStmtList.addAll(areaCodes);
			}

			if (StringUtils.hasText(criteria.getAllotmentType())) {
				addClause(whereClause, preparedStmtList);
				whereClause.append(" LOWER(p.allotment_type) = ? ");
				preparedStmtList.add(criteria.getAllotmentType().trim().toLowerCase());
			}

			if (StringUtils.hasText(criteria.getPropertyName())) {
				addClause(whereClause, preparedStmtList);
				whereClause.append(" LOWER(p.property_name) LIKE ? ");
				preparedStmtList.add("%" + criteria.getPropertyName().trim().toLowerCase() + "%");
			}

			if (criteria.getIsActive() != null) {
				addClause(whereClause, preparedStmtList);
				whereClause.append(" p.is_active = ? ");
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

		whereClause.append(" ORDER BY p.property_id ASC LIMIT ? OFFSET ? ) ");
		preparedStmtList.add(limit);
		preparedStmtList.add(offset);

		return CTE_PREFIX + whereClause + OUTER_SELECT;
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
