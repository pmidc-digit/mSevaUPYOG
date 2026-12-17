package org.egov.rl.services.repository.rowmapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.egov.rl.services.models.AuditDetails;
import org.egov.rl.services.models.RLArea;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class AreaRowMapper implements ResultSetExtractor<List<RLArea>> {

	@Autowired
	private ObjectMapper mapper;

	@Override
	public List<RLArea> extractData(ResultSet rs) throws SQLException, DataAccessException {
		List<RLArea> areas = new ArrayList<>();
		while (rs.next()) {
			AuditDetails auditDetails = AuditDetails.builder()
					.createdBy(rs.getString("created_by"))
					.createdTime(rs.getLong("created_time"))
					.lastModifiedBy(rs.getString("lastmodified_by"))
					.lastModifiedTime(rs.getObject("lastmodified_time") != null ? rs.getLong("lastmodified_time") : null)
					.build();

			RLArea area = RLArea.builder()
					.id(rs.getString("id"))
					.tenantId(rs.getString("tenant_id"))
					.code(rs.getString("code"))
					.name(rs.getString("name"))
					.isActive(rs.getBoolean("is_active"))
					.additionalDetails(parseJsonNode(rs.getString("additional_details")))
					.auditDetails(auditDetails)
					.build();
			areas.add(area);
		}
		return areas;
	}

	private JsonNode parseJsonNode(String json) {
		if (!StringUtils.hasText(json)) {
			return null;
		}
		try {
			return mapper.readTree(json);
		} catch (Exception e) {
			throw new RuntimeException("Failed to parse area additional_details JSON", e);
		}
	}
}
