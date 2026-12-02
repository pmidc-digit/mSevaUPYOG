package org.egov.hrms.service;

import static org.junit.Assert.assertEquals;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minidev.json.JSONArray;

import org.egov.common.contract.request.RequestInfo;
import org.egov.hrms.model.Employee;
import org.egov.hrms.model.SMSRequest;
import org.egov.hrms.producer.HRMSProducer;
import org.egov.hrms.repository.RestCallRepository;
import org.egov.hrms.web.contract.EmployeeRequest;
import org.egov.hrms.web.contract.User;
import org.egov.mdms.model.MdmsResponse;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

@RunWith(MockitoJUnitRunner.class)
public class NotificationServiceTest {

    @Mock
    private HRMSProducer producer;

    @Mock
    private RestCallRepository repository;

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private MDMSService mdmsService;

    @InjectMocks
    private NotificationService notificationService;

    private static final String SMS_TOPIC = "egov.core.notification.sms";
    private static final String APP_LINK = "https://mseva.lgpunjab.gov.in/employee/user/login";
    private static final String TEMPLATE = "Hi $employeename, Welcome to mSeva. Your profile has been successfully set-up : Username - $username Password - $password City - $city you can visit your profile at $applink";

    @Before
    public void setUp() {
        ReflectionTestUtils.setField(notificationService, "smsTopic", SMS_TOPIC);
        ReflectionTestUtils.setField(notificationService, "appLink", APP_LINK);
        ReflectionTestUtils.setField(notificationService, "localizationHost", "http://localhost:8080");
        ReflectionTestUtils.setField(notificationService, "localizationSearchEndpoint", "/localization/messages/v1/_search");
    }

    @Test
    public void testSendNotificationReplacesCityFromMdms() {
        mockLocalizationTemplate(TEMPLATE);
        mockMdmsTenants("pb.sasnagar", "S.A.S Nagar");

        Employee emp = Employee.builder()
                .uuid("emp-uuid-1")
                .code("EMP001")
                .tenantId("pb.sasnagar")
                .user(User.builder().name("Rahul").mobileNumber("9876543210").build())
                .build();

        EmployeeRequest request = EmployeeRequest.builder()
                .requestInfo(new RequestInfo())
                .employees(Collections.singletonList(emp))
                .build();

        Map<String, String> pwdMap = Collections.singletonMap("emp-uuid-1", "Pass@123");

        notificationService.sendNotification(request, pwdMap);

        ArgumentCaptor<SMSRequest> smsCaptor = ArgumentCaptor.forClass(SMSRequest.class);
        verify(producer).push(eq(SMS_TOPIC), eq("9876543210"), smsCaptor.capture());

        assertEquals(
                "Hi Rahul, Welcome to mSeva. Your profile has been successfully set-up : Username - EMP001 Password - Pass@123 City - S.A.S Nagar you can visit your profile at https://mseva.lgpunjab.gov.in/employee/user/login",
                smsCaptor.getValue().getMessage());
    }

    @Test
    public void testSendNotificationFallsBackToFormattedTenantWhenMdmsFailsAndHandlesMultipleEmployees() {
        mockLocalizationTemplate(TEMPLATE);
        when(mdmsService.fetchMDMSDataTenant(any(RequestInfo.class), eq("pb")))
                .thenThrow(new RuntimeException("MDMS unavailable"));

        Employee emp1 = Employee.builder()
                .uuid("emp-uuid-1")
                .code("EMP001")
                .tenantId("pb.amritsar")
                .user(User.builder().name("Alice").mobileNumber("9876543210").build())
                .build();
        Employee emp2 = Employee.builder()
                .uuid("emp-uuid-2")
                .code("EMP002")
                .tenantId("pb.ludhiana")
                .user(User.builder().name("Bob").mobileNumber("9876543211").build())
                .build();

        EmployeeRequest request = EmployeeRequest.builder()
                .requestInfo(new RequestInfo())
                .employees(Arrays.asList(emp1, emp2))
                .build();

        Map<String, String> pwdMap = new HashMap<>();
        pwdMap.put("emp-uuid-1", "Pwd1");
        pwdMap.put("emp-uuid-2", "Pwd2");

        notificationService.sendNotification(request, pwdMap);

        ArgumentCaptor<SMSRequest> smsCaptor = ArgumentCaptor.forClass(SMSRequest.class);
        verify(producer, times(2)).push(eq(SMS_TOPIC), anyString(), smsCaptor.capture());

        List<SMSRequest> sent = smsCaptor.getAllValues();
        assertEquals(
                "Hi Alice, Welcome to mSeva. Your profile has been successfully set-up : Username - EMP001 Password - Pwd1 City - Amritsar you can visit your profile at https://mseva.lgpunjab.gov.in/employee/user/login",
                sent.get(0).getMessage());
        assertEquals(
                "Hi Bob, Welcome to mSeva. Your profile has been successfully set-up : Username - EMP002 Password - Pwd2 City - Ludhiana you can visit your profile at https://mseva.lgpunjab.gov.in/employee/user/login",
                sent.get(1).getMessage());
    }

    private void mockLocalizationTemplate(String template) {
        Map<String, Object> msgObj = new HashMap<>();
        msgObj.put("code", "hrms.employee.create.notification");
        msgObj.put("message", template);

        Map<String, Object> locResp = new HashMap<>();
        locResp.put("messages", Collections.singletonList(msgObj));

        when(repository.fetchResult(any(StringBuilder.class), any())).thenReturn(locResp);
    }

    private void mockMdmsTenants(String code, String cityName) {
        Map<String, Object> cityMap = new HashMap<>();
        cityMap.put("name", cityName);

        Map<String, Object> tenantEntry = new HashMap<>();
        tenantEntry.put("code", code);
        tenantEntry.put("name", cityName);
        tenantEntry.put("city", cityMap);

        JSONArray tenantsArray = new JSONArray();
        tenantsArray.add(tenantEntry);

        Map<String, JSONArray> tenantModule = new HashMap<>();
        tenantModule.put("tenants", tenantsArray);

        Map<String, Map<String, JSONArray>> mdmsRes = new HashMap<>();
        mdmsRes.put("tenant", tenantModule);

        MdmsResponse mdmsResponse = new MdmsResponse();
        mdmsResponse.setMdmsRes(mdmsRes);

        when(mdmsService.fetchMDMSDataTenant(any(RequestInfo.class), eq("pb"))).thenReturn(mdmsResponse);
    }
}
