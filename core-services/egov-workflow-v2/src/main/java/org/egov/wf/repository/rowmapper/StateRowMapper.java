package org.egov.wf.repository.rowmapper;

import org.egov.wf.web.models.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

@Component
public class StateRowMapper implements ResultSetExtractor<List<State>> {

    public List<State> extractData(ResultSet rs) throws SQLException, DataAccessException {
    	List<State> states = new ArrayList<>();

        while (rs.next()){
            AuditDetails auditdetails = AuditDetails.builder()
                    .createdBy(rs.getString("createdBy"))
                    .createdTime(rs.getLong("createdTime"))
                    .lastModifiedBy(rs.getString("lastModifiedBy"))
                    .lastModifiedTime(rs.getLong("lastModifiedTime"))
                    .build();

            Long sla = rs.getLong("sla");
            if (rs.wasNull()) {
                sla = null;
            }

            State state = State.builder()
                .tenantId(rs.getString("tenantId"))
                .uuid(rs.getString("uuid"))
                .state(rs.getString("state"))
                .sla(sla)
                .applicationStatus(rs.getString("applicationStatus"))
                .isStartState(rs.getBoolean("isStartState"))
                .isTerminateState(rs.getBoolean("isTerminateState"))
                .docUploadRequired(rs.getBoolean("docuploadrequired"))
                .isStateUpdatable(rs.getBoolean("isStateUpdatable"))
                .businessServiceId(rs.getString("businessserviceid"))
                .auditDetails(auditdetails)
                .build();
            states.add(state);
        }
        return states;
    }

    }
