package org.egov.wf.repository.rowmapper;

import org.egov.wf.web.models.AuditDetails;
import org.egov.wf.web.models.AutoJumpConfig;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Component
public class AutoJumpConfigRowMapper implements ResultSetExtractor<List<AutoJumpConfig>> {

    @Override
    public List<AutoJumpConfig> extractData(ResultSet rs) throws SQLException, DataAccessException {
    	List<AutoJumpConfig> autoJumpConfigsList = new ArrayList<AutoJumpConfig>();
    	while(rs.next()) {
    		AuditDetails auditDetails = AuditDetails.builder()
                    .createdBy(rs.getString("created_by"))
                    .createdTime(rs.getLong("created_date"))
                    .lastModifiedBy(rs.getString("last_modified_by"))
                    .lastModifiedTime(rs.getLong("last_modified_date"))
                    .build();

            autoJumpConfigsList.add(AutoJumpConfig.builder()
                    .id(rs.getString("id"))
                    .roleCode(rs.getString("role_code"))
                    .tenantId(rs.getString("tenantid"))
                    .category(rs.getString("category"))
                    .subcategory(rs.getString("subcategory"))
                    .module(rs.getString("module"))
                    .isActive(rs.getBoolean("isactive"))
                    .auditDetails(auditDetails)
                    .build());
    	}
        return autoJumpConfigsList;
    }
}