package org.egov.rl.services.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.egov.common.contract.request.RequestInfo;
import org.egov.rl.services.models.AllotmentDetails;
import org.egov.rl.services.models.AllotmentRequest;
import org.egov.rl.services.models.AuditDetails;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.RentRevision;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AllotmentEnrichmentServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private AllotmentEnrichmentService createService(BoundaryService boundaryService) {
        AllotmentEnrichmentService service = new AllotmentEnrichmentService();
        ReflectionTestUtils.setField(service, "boundaryService", boundaryService);
        ReflectionTestUtils.setField(service, "mapper", mapper);
        return service;
    }

    @Test
    void testEnrichRentRevisionPrefersPropertyDetailsBaseRentOverRootAdditionalDetails() {
        BoundaryService boundaryService = mock(BoundaryService.class);
        AllotmentEnrichmentService service = createService(boundaryService);

        ObjectNode additionalDetails = mapper.createObjectNode();
        additionalDetails.put("baseRent", "1465");
        additionalDetails.put("lastRentRevisedDate", 1696636800000L);
        additionalDetails.put("incrementPercentage", "15");
        additionalDetails.put("incrementPeriodMonths", "36");
        ArrayNode propArray = mapper.createArrayNode();
        ObjectNode propNode = mapper.createObjectNode();
        propNode.put("baseRent", "1297");
        propArray.add(propNode);
        additionalDetails.set("propertyDetails", propArray);

        AllotmentDetails details = AllotmentDetails.builder()
                .id("allot-1")
                .tenantId("pb.jaitu")
                .additionalDetails(additionalDetails)
                .build();
        AllotmentRequest request = AllotmentRequest.builder()
                .requestInfo(new RequestInfo())
                .allotment(Collections.singletonList(details))
                .build();

        service.enrichRentRevision(request, AuditDetails.builder().createdBy("u1").createdTime(1000L).build());

        verifyNoInteractions(boundaryService);
        assertNotNull(details.getRentRevisions());
        assertEquals(1, details.getRentRevisions().size());
        RentRevision rev = details.getRentRevisions().get(0);
        assertEquals(new BigDecimal("1297"), rev.getRevisedRent());
    }

    @Test
    void testEnrichRentRevisionFallsBackToMdmsThenRootAdditionalDetailsBaseRent() {
        BoundaryService boundaryService = mock(BoundaryService.class);
        when(boundaryService.allPropertyList(any()))
                .thenReturn(Collections.singletonList(RLProperty.builder().baseRent("1297").build()))
                .thenReturn(Collections.emptyList());

        AllotmentEnrichmentService service = createService(boundaryService);

        ObjectNode detailsWithNullPropRent = mapper.createObjectNode();
        detailsWithNullPropRent.put("baseRent", "1465");
        detailsWithNullPropRent.put("lastRentRevisedDate", 1696636800000L);
        ArrayNode propArray = mapper.createArrayNode();
        ObjectNode propNode = mapper.createObjectNode();
        propNode.putNull("baseRent");
        propArray.add(propNode);
        detailsWithNullPropRent.set("propertyDetails", propArray);

        AllotmentDetails first = AllotmentDetails.builder()
                .id("allot-2")
                .tenantId("pb.jaitu")
                .additionalDetails(detailsWithNullPropRent)
                .build();
        service.enrichRentRevision(
                AllotmentRequest.builder().requestInfo(new RequestInfo()).allotment(Collections.singletonList(first)).build(),
                AuditDetails.builder().createdBy("u1").createdTime(1000L).build());
        assertEquals(new BigDecimal("1297"), first.getRentRevisions().get(0).getRevisedRent());

        AllotmentDetails second = AllotmentDetails.builder()
                .id("allot-3")
                .tenantId("pb.jaitu")
                .additionalDetails(detailsWithNullPropRent.deepCopy())
                .build();
        service.enrichRentRevision(
                AllotmentRequest.builder().requestInfo(new RequestInfo()).allotment(Collections.singletonList(second)).build(),
                AuditDetails.builder().createdBy("u1").createdTime(1000L).build());
        assertEquals(new BigDecimal("1465"), second.getRentRevisions().get(0).getRevisedRent());
    }
}
