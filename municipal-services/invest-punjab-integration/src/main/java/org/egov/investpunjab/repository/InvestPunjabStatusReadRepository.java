package org.egov.investpunjab.repository;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read-only repository for eg_invest_punjab_status used to compute
 * totalActionsOnApplication and processDays before dispatching FastTrack updates.
 */
@Slf4j
@Repository
public class InvestPunjabStatusReadRepository {

    private static final String SELECT_METRICS_SQL =
            "SELECT totalactionsonapplication, createdtime FROM eg_invest_punjab_status WHERE ipin = ? AND appid = ?";

    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public InvestPunjabStatusReadRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public ExistingStatusMetrics findMetricsByIPinAndAppId(String iPin, String appId) {
        if (StringUtils.isBlank(iPin) || StringUtils.isBlank(appId)) {
            return null;
        }
        try {
            return jdbcTemplate.query(SELECT_METRICS_SQL, new Object[]{iPin.trim(), appId.trim()}, rs -> {
                if (rs.next()) {
                    Integer totalActions = (Integer) rs.getObject("totalactionsonapplication");
                    Long createdTime = (Long) rs.getObject("createdtime");
                    return new ExistingStatusMetrics(totalActions, createdTime);
                }
                return null;
            });
        } catch (Exception e) {
            log.warn("Failed to read existing status metrics for iPin: {}, appId: {} (using defaults): {}",
                    iPin, appId, e.getMessage());
            return null;
        }
    }

    @Getter
    @AllArgsConstructor
    public static class ExistingStatusMetrics {
        private final Integer totalActionsOnApplication;
        private final Long createdTime;
    }
}
