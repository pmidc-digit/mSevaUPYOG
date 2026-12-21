package org.egov.pgr.consumer;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.pgr.contract.Address;
import org.egov.pgr.contract.ServiceRequest;
import org.egov.pgr.model.ActionInfo;
import org.egov.pgr.model.Service;
import org.egov.pgr.producer.PGRProducer;
import org.egov.pgr.repository.ServiceRequestRepository;
import org.egov.pgr.repository.SwachhataRetryRepository;
import org.egov.pgr.service.GrievanceService;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.*;

import static org.hamcrest.Matchers.containsString;
import static org.junit.Assert.*;
import static org.mockito.Matchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@RunWith(MockitoJUnitRunner.class)
public class SwachhataIntegrationTest {

    @Mock
    private GrievanceService grievanceService;

    @Mock
    private ServiceRequestRepository serviceRequestRepository;

    @Mock
    private SwachhataRetryRepository swachhataRetryRepository;

    @Mock
    private PGRProducer pgrProducer;

    @InjectMocks
    private SwachhataIntegration swachhataIntegration;

    private RestTemplate restTemplate;
    private MockRestServiceServer mockServer;

    @Before
    public void setUp() {
        restTemplate = new RestTemplate();
        mockServer = MockRestServiceServer.createServer(restTemplate);

        swachhataIntegration = Mockito.spy(swachhataIntegration);
        Mockito.doReturn(restTemplate).when(swachhataIntegration).createRestTemplate(anyInt(), anyInt());

        ReflectionTestUtils.setField(swachhataIntegration, "swachhataEnabled", true);
        ReflectionTestUtils.setField(swachhataIntegration, "postComplaintUrl", "https://api.swachh.city/sbm/v1/post-complaint");
        ReflectionTestUtils.setField(swachhataIntegration, "updateStatusUrl", "https://api.swachh.city/engineer/v1/complaint-status-update");
        ReflectionTestUtils.setField(swachhataIntegration, "deviceOs", "external");
        ReflectionTestUtils.setField(swachhataIntegration, "apiKey", "af4e61d75d2782a33eac7641e42bba6f");
        ReflectionTestUtils.setField(swachhataIntegration, "mdmsHost", "http://mdms:8080");
        ReflectionTestUtils.setField(swachhataIntegration, "mdmsEndpoint", "/egov-mdms-service/v1/_search");
        ReflectionTestUtils.setField(swachhataIntegration, "filestoreHost", "http://filestore:8080");
        ReflectionTestUtils.setField(swachhataIntegration, "filestoreUrlEndpoint", "/filestore/v1/files/url");
        ReflectionTestUtils.setField(swachhataIntegration, "updateSwachhataIdTopic", "update-swachhata-pgrid");
        ReflectionTestUtils.setField(swachhataIntegration, "failedSwachhataTopic", "swachhata-failed-records");
    }

    @Test
    public void testExtractNumericComplaintId() {
        assertEquals("28597596", SwachhataIntegration.extractNumericComplaintId("W03000C28597596"));
        assertEquals("28597596", SwachhataIntegration.extractNumericComplaintId("28597596"));
        assertNull(SwachhataIntegration.extractNumericComplaintId(""));
        assertNull(SwachhataIntegration.extractNumericComplaintId("ABC"));
    }

    @Test
    public void testMapActionToSwachhataStatusId() {
        assertEquals(Integer.valueOf(3), SwachhataIntegration.mapActionToSwachhataStatusId("assign"));
        assertEquals(Integer.valueOf(3), SwachhataIntegration.mapActionToSwachhataStatusId("reassign"));
        assertEquals(Integer.valueOf(4), SwachhataIntegration.mapActionToSwachhataStatusId("resolve"));
        assertEquals(Integer.valueOf(6), SwachhataIntegration.mapActionToSwachhataStatusId("reject"));
        assertNull(SwachhataIntegration.mapActionToSwachhataStatusId("open"));
        assertNull(SwachhataIntegration.mapActionToSwachhataStatusId("close"));
    }

    @Test
    public void testPostComplaintSkipsWhenNoImageAttached() {
        ServiceRequest req = buildSampleRequest("pb.jalandhar", "GarbageDump", null);
        Map<String, Object> result = swachhataIntegration.processPostComplaint(req);
        assertEquals("SKIPPED_NO_IMAGE", result.get("status"));
    }

    @Test
    public void testPostComplaintSkipsWhenVendorMappingMissingOrInactive() {
        ServiceRequest req = buildSampleRequest("pb.jalandhar", "GarbageDump",
                Collections.singletonList("https://cdn.example.com/img1.jpg"));
        when(swachhataRetryRepository.findServiceRequestSummary("PB-PGR-001")).thenReturn(null);
        when(swachhataRetryRepository.findActiveVendorCredentials("pb.jalandhar")).thenReturn(null);

        Map<String, Object> result = swachhataIntegration.processPostComplaint(req);
        assertEquals("SKIPPED_NO_ACTIVE_VENDOR_MAPPING", result.get("status"));
    }

    @Test
    public void testBuildQueryUriEncodesFileUrlCleanly() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("vendor_name", "demo");
        params.put("file", "https://mseva.lgpunjab.gov.in/filestore/v1/files/viewfile?name=pb%2FRainmaker%2Fimg.jpg");
        java.net.URI uri = swachhataIntegration.buildQueryUri("https://api.swachh.city/sbm/v1/post-complaint", params);
        assertEquals(
                "https://api.swachh.city/sbm/v1/post-complaint?vendor_name=demo&file=https%3A%2F%2Fmseva.lgpunjab.gov.in%2Ffilestore%2Fv1%2Ffiles%2Fviewfile%3Fname%3Dpb%252FRainmaker%252Fimg.jpg",
                uri.toString());
    }

    @Test
    public void testPostComplaintSuccessPersistsGenericId() {
        ServiceRequest req = buildSampleRequest("pb.jalandhar", "GarbageDump",
                Collections.singletonList("https://cdn.example.com/img1.jpg"));

        Map<String, String> creds = new HashMap<>();
        creds.put("vendor_name", "demo");
        creds.put("access_key", "demo123");

        when(swachhataRetryRepository.findServiceRequestSummary("PB-PGR-001")).thenReturn(null);
        when(swachhataRetryRepository.findActiveVendorCredentials("pb.jalandhar")).thenReturn(creds);
        when(serviceRequestRepository.fetchResult(any(StringBuilder.class), any()))
                .thenReturn(buildMdmsResponse("pb.jalandhar", "demo", "demo123", "GarbageDump", 3));
        when(grievanceService.getMohallNames(any(), anyString(), anyList(), anyString(), anyString()))
                .thenReturn(Collections.singletonMap("MOH1", "Civil Lines"));

        mockServer.expect(requestTo(containsString("https://api.swachh.city/sbm/v1/post-complaint")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(requestTo(containsString("vendor_name=demo")))
                .andExpect(requestTo(containsString("access_key=demo123")))
                .andExpect(requestTo(containsString("categoryId=3")))
                .andExpect(requestTo(containsString("deviceOs=external")))
                .andRespond(withSuccess(
                        "{\"httpCode\":201,\"code\":2001,\"message\":\"Complaint saved successfully\",\"complaint\":{\"generic_id\":\"W03000C28597596\"}}",
                        MediaType.APPLICATION_JSON));

        Map<String, Object> result = swachhataIntegration.processPostComplaint(req);
        mockServer.verify();

        assertEquals("SUCCESS", result.get("status"));
        assertEquals("W03000C28597596", result.get("swachhataComplaintId"));
        verify(pgrProducer).push(eq("update-swachhata-pgrid"), eq("W03000C28597596"), eq(req));
    }

    @Test
    public void testStatusUpdateSkipsResolveWithoutImage() {
        ServiceRequest req = buildSampleRequest("pb.jalandhar", "GarbageDump", null);
        req.getServices().get(0).setSwachhataComplaintId("W03000C28597596");
        req.getActionInfo().get(0).setAction("resolve");

        Map<String, Object> result = swachhataIntegration.processStatusUpdate(req);
        assertEquals("SKIPPED_NO_IMAGE_FOR_RESOLVE", result.get("status"));
    }

    @Test
    public void testStatusUpdateHandles422WithCode2000Success() {
        ServiceRequest req = buildSampleRequest("pb.jalandhar", "GarbageDump",
                Collections.singletonList("https://cdn.example.com/resolved.jpg"));
        req.getActionInfo().get(0).setAction("resolve");
        req.getActionInfo().get(0).setComment("Cleaned spot");

        Map<String, Object> summary = new HashMap<>();
        summary.put("swachhata_complaint_id", "W03000C28597596");
        Map<String, String> creds = new HashMap<>();
        creds.put("vendor_name", "demo");
        creds.put("access_key", "demo123");
        when(swachhataRetryRepository.findServiceRequestSummary("PB-PGR-001")).thenReturn(summary);
        when(swachhataRetryRepository.findActiveVendorCredentials("pb.jalandhar")).thenReturn(creds);

        mockServer.expect(requestTo(containsString("https://api.swachh.city/engineer/v1/complaint-status-update")))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(requestTo(containsString("statusId=4")))
                .andExpect(requestTo(containsString("complaintId=28597596")))
                .andExpect(requestTo(containsString("apiKey=af4e61d75d2782a33eac7641e42bba6f")))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"httpCode\":422,\"code\":2000,\"message\":\"Complaint status updated\",\"complaint\":{\"id\":417}}"));

        Map<String, Object> result = swachhataIntegration.processStatusUpdate(req);
        mockServer.verify();

        assertEquals("SUCCESS", result.get("status"));
    }

    private ServiceRequest buildSampleRequest(String tenantId, String serviceCode, List<String> media) {
        User user = new User();
        user.setId(101L);
        RequestInfo requestInfo = RequestInfo.builder().userInfo(user).build();

        Address addr = Address.builder()
                .tenantId(tenantId)
                .city("Jalandhar")
                .mohalla("MOH1")
                .landmark("Near Clock Tower")
                .houseNoAndStreetName("12 Main Road")
                .latitude(31.3260)
                .longitude(75.5762)
                .build();

        Service service = Service.builder()
                .serviceRequestId("PB-PGR-001")
                .tenantId(tenantId)
                .serviceCode(serviceCode)
                .phone("9876543210")
                .firstName("Jeeva")
                .lat(31.3260)
                .longitutde(75.5762)
                .addressDetail(addr)
                .build();

        ActionInfo actionInfo = ActionInfo.builder()
                .action("open")
                .media(media)
                .build();

        return ServiceRequest.builder()
                .requestInfo(requestInfo)
                .services(Collections.singletonList(service))
                .actionInfo(Collections.singletonList(actionInfo))
                .build();
    }

    private Map<String, Object> buildMdmsResponse(String tenantId, String vendorName, String accessKey,
                                                  String serviceCode, int categoryId) {
        Map<String, Object> cred = new HashMap<>();
        cred.put("tenantId", tenantId);
        cred.put("vendor_name", vendorName);
        cred.put("access_key", accessKey);
        cred.put("active", true);

        Map<String, Object> cat = new HashMap<>();
        cat.put("msevaServiceCode", serviceCode);
        cat.put("categoryId", categoryId);
        cat.put("active", true);

        Map<String, Object> tenantMod = new HashMap<>();
        tenantMod.put("swachhataCredentials", Collections.singletonList(cred));
        tenantMod.put("swachhataCategoryMapping", Collections.singletonList(cat));

        Map<String, Object> mdmsRes = new HashMap<>();
        mdmsRes.put("tenant", tenantMod);

        Map<String, Object> root = new HashMap<>();
        root.put("MdmsRes", mdmsRes);
        return root;
    }
}
