package org.egov.wf.repository;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.egov.wf.config.WorkflowConfig;
import org.egov.wf.repository.querybuilder.AutoJumpConfigQueryBuilder;
import org.egov.wf.repository.rowmapper.AutoJumpConfigRowMapper;
import org.egov.wf.web.models.AutoJumpConfig;
import org.egov.wf.web.models.AutoJumpConfigRequest;
import org.egov.wf.web.models.AutoJumpConfigSearchCriteria;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
@Slf4j
@RequiredArgsConstructor
public class AutoJumpConfigRepository {

    private final JdbcTemplate jdbcTemplate;
    private final AutoJumpConfigQueryBuilder queryBuilder;
    private final AutoJumpConfigRowMapper rowMapper;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final WorkflowConfig workflowConfig;

    public List<AutoJumpConfig> search(AutoJumpConfigSearchCriteria criteria) {
        List<Object> preparedStmtList = new ArrayList<>();
        String query = queryBuilder.getSearchQuery(criteria, preparedStmtList);
        log.debug("AutoJumpConfig search query: {} with params: {}", query, preparedStmtList);
        return jdbcTemplate.query(query, preparedStmtList.toArray(), rowMapper);
    }
    
    public void save(AutoJumpConfigRequest request) {
    	kafkaTemplate.send(workflowConfig.getSaveAutoJumpConfigTopic(), request);
    }
    
    public void update(AutoJumpConfigRequest request) {
    	kafkaTemplate.send(workflowConfig.getUpdateAutoJumpConfigTopic(), request);
    }
}