package org.egov.wf.repository.rowmapper;

import org.egov.wf.web.models.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

@Component
public class BusinessServiceBaseRowMapper implements ResultSetExtractor<List<BusinessService>> {

    public List<BusinessService> extractData(ResultSet rs) throws SQLException, DataAccessException {
        Map<String,BusinessService> businessServiceMap = new HashMap<>();

        while (rs.next()){
            String uuid = rs.getString("uuid");
            BusinessService businessService = businessServiceMap.get(uuid);
            if(businessService==null){
                Long lastModifiedTime = rs.getLong("lastModifiedTime");
                if (rs.wasNull()) {
                    lastModifiedTime = null;
                }
                AuditDetails auditdetails = AuditDetails.builder()
                        .createdBy(rs.getString("createdBy"))
                        .createdTime(rs.getLong("createdTime"))
                        .lastModifiedBy(rs.getString("lastModifiedBy"))
                        .lastModifiedTime(lastModifiedTime)
                        .build();
                businessService = BusinessService.builder()
                        .tenantId(rs.getString("tenantId"))
                        .getUri(rs.getString("geturi"))
                        .postUri(rs.getString("posturi"))
                        .businessService(rs.getString("businessService"))
                        .business(rs.getString("business"))
                        .uuid(uuid)
                        .businessServiceSla(rs.getLong("businessservicesla"))
                        .auditDetails(auditdetails)
                        .build();
                businessServiceMap.put(uuid,businessService);
            }
        }
        return new LinkedList<>(businessServiceMap.values());
    }

    }
