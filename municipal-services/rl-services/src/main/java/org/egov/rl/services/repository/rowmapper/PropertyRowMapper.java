package org.egov.rl.services.repository.rowmapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.egov.rl.services.models.AuditDetails;
import org.egov.rl.services.models.GeoLocation;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.RentPeriod;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class PropertyRowMapper implements ResultSetExtractor<List<RLProperty>> {

	@Autowired
	private ObjectMapper mapper;

	@Override
	public List<RLProperty> extractData(ResultSet rs) throws SQLException, DataAccessException {
		Map<String, RLProperty> propertyMap = new LinkedHashMap<>();

		while (rs.next()) {
			String pkId = rs.getString("id");
			RLProperty property = propertyMap.get(pkId);
			if (property == null) {
				Double latitude = rs.getObject("latitude") != null ? rs.getDouble("latitude") : null;
				Double longitude = rs.getObject("longitude") != null ? rs.getDouble("longitude") : null;
				GeoLocation geoLocation = GeoLocation.builder()
						.latitude(latitude)
						.longitude(longitude)
						.build();

				BigDecimal areaBigDec = rs.getBigDecimal("property_size_or_area");
				Double propertySizeOrArea = areaBigDec != null ? areaBigDec.doubleValue() : null;

				AuditDetails auditDetails = AuditDetails.builder()
						.createdBy(rs.getString("created_by"))
						.createdTime(rs.getLong("created_time"))
						.lastModifiedBy(rs.getString("lastmodified_by"))
						.lastModifiedTime(rs.getObject("lastmodified_time") != null ? rs.getLong("lastmodified_time") : null)
						.build();

				property = RLProperty.builder()
						.id(pkId)
						.tenantId(rs.getString("tenant_id"))
						.propertyId(rs.getString("property_id"))
						.propertyName(rs.getString("property_name"))
						.allotmentType(rs.getString("allotment_type"))
						.propertySizeOrArea(propertySizeOrArea)
						.address(rs.getString("address"))
						.areaCode(rs.getString("area_code"))
						.geoLocation(geoLocation)
						.propertyImage(rs.getString("property_image"))
						.baseRent(rs.getString("base_rent"))
						.securityDeposit(rs.getString("security_deposit"))
						.type(rs.getString("type"))
						.feesPeriodCycle(rs.getString("fees_period_cycle"))
						.penaltyType(rs.getString("penalty_type"))
						.penaltyRate(rs.getBigDecimal("penalty_rate"))
						.penaltyFlatAmount(rs.getBigDecimal("penalty_flat_amount"))
						.isActive(rs.getBoolean("is_active"))
						.additionalDetails(parseJsonNode(rs.getString("additional_details")))
						.auditDetails(auditDetails)
						.rents(new ArrayList<>())
						.build();

				propertyMap.put(pkId, property);
			}

			String rentId = rs.getString("rp_id");
			if (rentId != null) {
				RentPeriod rentPeriod = RentPeriod.builder()
						.fromPeriod(rs.getString("rp_from_period"))
						.toPeriod(rs.getString("rp_to_period"))
						.rent(rs.getBigDecimal("rp_rent"))
						.build();
				property.getRents().add(rentPeriod);
			}
		}

		return new ArrayList<>(propertyMap.values());
	}

	private JsonNode parseJsonNode(String json) {
		if (!StringUtils.hasText(json)) {
			return null;
		}
		try {
			return mapper.readTree(json);
		} catch (Exception e) {
			throw new RuntimeException("Failed to parse property additional_details JSON", e);
		}
	}
}
