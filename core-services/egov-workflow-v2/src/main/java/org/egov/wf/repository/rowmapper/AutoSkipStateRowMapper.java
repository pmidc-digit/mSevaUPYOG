package org.egov.wf.repository.rowmapper;

import org.egov.wf.web.models.AuditDetails;
import org.egov.wf.web.models.AutoSkipState;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Component
public class AutoSkipStateRowMapper implements ResultSetExtractor<List<AutoSkipState>> {

    @Override
    public List<AutoSkipState> extractData(ResultSet rs) throws SQLException, DataAccessException {
        List<AutoSkipState> autoSkipStates = new ArrayList<>();

        while (rs.next()) {

            Long createdDate = rs.getLong("created_date");
            if (rs.wasNull()) createdDate = null;

            Long lastModifiedDate = rs.getLong("last_modified_date");
            if (rs.wasNull()) lastModifiedDate = null;

            AuditDetails auditDetails = AuditDetails.builder()
                    .createdBy(rs.getString("created_by"))
                    .createdTime(createdDate)
                    .lastModifiedBy(rs.getString("last_modified_by"))
                    .lastModifiedTime(lastModifiedDate)
                    .build();

            AutoSkipState autoSkipState = AutoSkipState.builder()
                    .id(rs.getString("id"))
                    .tenantId(rs.getString("tenantid"))
                    .businessService(rs.getString("business_service"))
                    .module(rs.getString("module"))
                    .state(rs.getString("state"))
                    .isActive(rs.getBoolean("isactive"))
                    .comment(rs.getString("comment"))
                    .auditDetails(auditDetails)
                    .build();

            autoSkipStates.add(autoSkipState);
        }

        return autoSkipStates;
    }
}
