package org.egov.gccalculation.repository;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.extern.slf4j.Slf4j;

@Repository
@Slf4j
public class GarbageConnectionRepository {

	private static final String WS_ADDTNL_DTL_QUERY = "select additionaldetails from eg_gc_connection ";

	@Autowired
	private JdbcTemplate jdbcTemplate;

	public String fetchConnectionAdditonalDetails(String connectionNumber, String tenantId) {
		log.info("fetchConnectionAdditonalDetails- connectionNumber : "+connectionNumber);
		List<Object> presparedStmtList = new ArrayList<>();
		StringBuilder query = new StringBuilder(WS_ADDTNL_DTL_QUERY);
		query.append(" where status ='Active' and tenantid=?");
		query.append(" and connectionno =?");
		presparedStmtList.add(tenantId);
		presparedStmtList.add(connectionNumber);
		try {
			return jdbcTemplate.queryForObject(query.toString(), presparedStmtList.toArray(), String.class);
		} catch (EmptyResultDataAccessException e) {
			log.debug("No additional details found for connectionNumber: {} and tenantId: {}", connectionNumber, tenantId);
			return null;
		}
	}

}
