package org.egov.rl.services.repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.egov.rl.services.models.AreaSearchCriteria;
import org.egov.rl.services.models.RLArea;
import org.egov.rl.services.repository.builder.AreaQueryBuilder;
import org.egov.rl.services.repository.rowmapper.AreaRowMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Repository
public class AreaRepository {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private AreaQueryBuilder queryBuilder;

	@Autowired
	private AreaRowMapper rowMapper;

	public List<RLArea> search(AreaSearchCriteria criteria) {
		List<Object> preparedStmtList = new ArrayList<>();
		String query = queryBuilder.getAreaSearchQuery(criteria, preparedStmtList);
		log.debug("Area search query: {}", query);
		return jdbcTemplate.query(query, preparedStmtList.toArray(), rowMapper);
	}

	public Set<String> findExistingCodes(String tenantId, Set<String> codes) {
		if (CollectionUtils.isEmpty(codes)) {
			return Collections.emptySet();
		}
		StringBuilder placeholders = new StringBuilder();
		List<Object> params = new ArrayList<>();
		params.add(tenantId);
		int i = 0;
		for (String code : codes) {
			if (i++ > 0) {
				placeholders.append(", ");
			}
			placeholders.append("?");
			params.add(code);
		}
		String sql = "SELECT code FROM eg_rl_area WHERE tenant_id = ? AND code IN (" + placeholders + ")";
		List<String> found = jdbcTemplate.queryForList(sql, params.toArray(), String.class);
		return new HashSet<>(found);
	}

	public Set<String> findActiveCodes(String tenantId, Set<String> codes) {
		if (CollectionUtils.isEmpty(codes)) {
			return Collections.emptySet();
		}
		StringBuilder placeholders = new StringBuilder();
		List<Object> params = new ArrayList<>();
		params.add(tenantId);
		int i = 0;
		for (String code : codes) {
			if (i++ > 0) {
				placeholders.append(", ");
			}
			placeholders.append("?");
			params.add(code);
		}
		String sql = "SELECT code FROM eg_rl_area WHERE tenant_id = ? AND is_active = true AND code IN (" + placeholders + ")";
		List<String> found = jdbcTemplate.queryForList(sql, params.toArray(), String.class);
		return new HashSet<>(found);
	}
}
