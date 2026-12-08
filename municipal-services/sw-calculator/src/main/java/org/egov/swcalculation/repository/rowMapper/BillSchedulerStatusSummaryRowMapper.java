package org.egov.swcalculation.repository.rowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.egov.swcalculation.web.models.AuditDetails;
import org.egov.swcalculation.web.models.BillSchedulerStatusSummary;
import org.egov.swcalculation.web.models.BillStatus;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

/**
 * Extracts aggregated bill scheduler status summaries from query results.
 */
@Component
public class BillSchedulerStatusSummaryRowMapper implements ResultSetExtractor<List<BillSchedulerStatusSummary>> {

	@Override
	public List<BillSchedulerStatusSummary> extractData(ResultSet rs) throws SQLException, DataAccessException {
		List<BillSchedulerStatusSummary> summaries = new ArrayList<>();

		while (rs.next()) {
			AuditDetails auditDetails = AuditDetails.builder()
					.createdBy(rs.getString("createdby"))
					.createdTime(getNullableLong(rs, "createdtime"))
					.lastModifiedBy(rs.getString("lastmodifiedby"))
					.lastModifiedTime(getNullableLong(rs, "lastmodifiedtime"))
					.build();

			BillSchedulerStatusSummary summary = BillSchedulerStatusSummary.builder()
					.id(rs.getString("id"))
					.tenantId(rs.getString("tenantid"))
					.locality(rs.getString("locality"))
					.group(rs.getString("groups"))
					.transactionType(rs.getString("transactiontype"))
					.status(BillStatus.fromValue(rs.getString("status")))
					.billingcycleStartdate(getNullableLong(rs, "billingcyclestartdate"))
					.billingcycleEnddate(getNullableLong(rs, "billingcycleenddate"))
					.totalConnections(getLongOrZero(rs, "total_connections"))
					.successCount(getLongOrZero(rs, "success_count"))
					.failureCount(getLongOrZero(rs, "failure_count"))
					.initiatedCount(getLongOrZero(rs, "initiated_count"))
					.lastConnectionUpdatedTime(getNullableLong(rs, "last_connection_updated_time"))
					.auditDetails(auditDetails)
					.build();

			summaries.add(summary);
		}
		return summaries;
	}

	private Long getNullableLong(ResultSet rs, String column) throws SQLException {
		Object value = rs.getObject(column);
		return value instanceof Number ? ((Number) value).longValue() : null;
	}

	private Long getLongOrZero(ResultSet rs, String column) throws SQLException {
		Long value = getNullableLong(rs, column);
		return value != null ? value : 0L;
	}
}
