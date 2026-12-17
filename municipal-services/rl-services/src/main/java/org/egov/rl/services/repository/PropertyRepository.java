package org.egov.rl.services.repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.egov.rl.services.models.PropertySearchCriteria;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.repository.builder.PropertyQueryBuilder;
import org.egov.rl.services.repository.rowmapper.PropertyRowMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Repository
public class PropertyRepository {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PropertyQueryBuilder queryBuilder;

	@Autowired
	private PropertyRowMapper rowMapper;

	public List<RLProperty> search(PropertySearchCriteria criteria) {
		List<Object> preparedStmtList = new ArrayList<>();
		String query = queryBuilder.getPropertySearchQuery(criteria, preparedStmtList);
		log.debug("Property search query: {}", query);
		return jdbcTemplate.query(query, preparedStmtList.toArray(), rowMapper);
	}

	public List<Long> getNextPropertyIdSequenceValues(int count) {
		if (count <= 0) {
			return Collections.emptyList();
		}
		String sql = "SELECT nextval('public.seq_eg_rl_property_id') FROM generate_series(1, ?)";
		return jdbcTemplate.queryForList(sql, new Object[] { count }, Long.class);
	}

	public String findSamplePropertyIdForTenant(String tenantId) {
		if (!StringUtils.hasText(tenantId)) {
			return null;
		}
		String sql = "SELECT property_id FROM eg_rl_property WHERE tenant_id = ? LIMIT 1";
		List<String> rows = jdbcTemplate.queryForList(sql, new Object[] { tenantId.trim() }, String.class);
		return rows.isEmpty() ? null : rows.get(0);
	}

	public Set<String> findExistingPropertyIds(String tenantId, Set<String> propertyIds) {
		if (CollectionUtils.isEmpty(propertyIds)) {
			return Collections.emptySet();
		}
		StringBuilder placeholders = new StringBuilder();
		List<Object> params = new ArrayList<>();
		params.add(tenantId);
		int i = 0;
		for (String propertyId : propertyIds) {
			if (i++ > 0) {
				placeholders.append(", ");
			}
			placeholders.append("?");
			params.add(propertyId);
		}
		String sql = "SELECT property_id FROM eg_rl_property WHERE tenant_id = ? AND property_id IN (" + placeholders + ")";
		List<String> found = jdbcTemplate.queryForList(sql, params.toArray(), String.class);
		return new HashSet<>(found);
	}

	public Map<String, String> findPropertyPkIdsByPropertyId(String tenantId, Set<String> propertyIds) {
		if (CollectionUtils.isEmpty(propertyIds)) {
			return Collections.emptyMap();
		}
		StringBuilder placeholders = new StringBuilder();
		List<Object> params = new ArrayList<>();
		params.add(tenantId);
		int i = 0;
		for (String propertyId : propertyIds) {
			if (i++ > 0) {
				placeholders.append(", ");
			}
			placeholders.append("?");
			params.add(propertyId);
		}
		String sql = "SELECT property_id, id FROM eg_rl_property WHERE tenant_id = ? AND property_id IN (" + placeholders + ")";
		Map<String, String> result = new HashMap<>();
		jdbcTemplate.query(sql, params.toArray(), rs -> {
			result.put(rs.getString("property_id"), rs.getString("id"));
		});
		return result;
	}
}
