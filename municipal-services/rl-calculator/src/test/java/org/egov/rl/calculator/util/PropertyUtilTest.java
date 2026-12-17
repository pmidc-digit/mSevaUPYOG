package org.egov.rl.calculator.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.calculator.repository.Repository;
import org.egov.rl.calculator.web.models.RLProperty;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PropertyUtilTest {

    @Test
    void testGetCalculateAmountCallsRlServicesPropertySearch() {
        Repository restRepo = mock(Repository.class);
        Configurations config = new Configurations();
        config.setRlServiceHost("http://localhost:8182");
        config.setRlPropertySearchEndpoint("/rl-services/property/v1/_search");

        PropertyUtil propertyUtil = new PropertyUtil();
        ReflectionTestUtils.setField(propertyUtil, "restRepo", restRepo);
        ReflectionTestUtils.setField(propertyUtil, "mapper", new ObjectMapper());
        ReflectionTestUtils.setField(propertyUtil, "config", config);

        Map<String, Object> propMap = new HashMap<>();
        propMap.put("propertyId", "PB-RL-JT20260000001");
        propMap.put("baseRent", "491");
        propMap.put("securityDeposit", "0");
        propMap.put("feesPeriodCycle", "MONTHLY");
        Map<String, Object> geo = new HashMap<>();
        geo.put("latitude", "");
        geo.put("longitude", "");
        propMap.put("geoLocation", geo);

        Map<String, Object> responseMap = new HashMap<>();
        responseMap.put("RLProperties", Collections.singletonList(propMap));
        when(restRepo.fetchResult(any(StringBuilder.class), any())).thenReturn(responseMap);

        List<RLProperty> result = propertyUtil.getCalculateAmount(
                "PB-RL-JT20260000001", new RequestInfo(), "pb.jaitu", "rentAndLease");

        ArgumentCaptor<StringBuilder> uriCaptor = ArgumentCaptor.forClass(StringBuilder.class);
        verify(restRepo).fetchResult(uriCaptor.capture(), any());
        assertEquals("http://localhost:8182/rl-services/property/v1/_search", uriCaptor.getValue().toString());
        assertEquals(1, result.size());
        assertEquals("491", result.get(0).getBaseRent());
        assertEquals("MONTHLY", result.get(0).getFeesPeriodCycle());
        assertNull(result.get(0).getGeoLocation().getLatitude());
    }

    @Test
    void testGetCalculateAmountThrowsWhenResponseMissing() {
        Repository restRepo = mock(Repository.class);
        Configurations config = new Configurations();
        config.setRlServiceHost("http://localhost:8182");
        config.setRlPropertySearchEndpoint("/rl-services/property/v1/_search");

        PropertyUtil propertyUtil = new PropertyUtil();
        ReflectionTestUtils.setField(propertyUtil, "restRepo", restRepo);
        ReflectionTestUtils.setField(propertyUtil, "mapper", new ObjectMapper());
        ReflectionTestUtils.setField(propertyUtil, "config", config);

        when(restRepo.fetchResult(any(StringBuilder.class), any())).thenReturn(null);

        assertThrows(CustomException.class, () ->
                propertyUtil.getCalculateAmount("PB-RL-JT20260000001", new RequestInfo(), "pb.jaitu", "rentAndLease"));
    }
}
