package org.egov.wf.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.wf.config.WorkflowConfig;
import org.egov.wf.producer.Producer;
import org.egov.wf.repository.ServiceRequestRepository;
import org.egov.wf.repository.WorKflowRepository;
import org.egov.wf.repository.querybuilder.WorkflowQueryBuilder;
import org.egov.wf.util.EscalationUtil;
import org.egov.wf.web.models.EmailRequest;
import org.egov.wf.web.models.ProcessInstance;
import org.egov.wf.web.models.ProcessInstanceReminderCriteria;
import org.egov.wf.web.models.ProcessStateAndAction;
import org.egov.wf.web.models.SMSRequest;
import org.egov.wf.web.models.State;
import org.egov.wf.web.models.UserWorkloadDigest;
import org.egov.wf.web.models.WorkflowReminderRequest;
import org.egov.wf.web.models.WorkflowReminderResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WorkflowNotificationChannelToggleTest {

    private static final String SMS_TOPIC = "egov.core.notification.sms";
    private static final String EMAIL_TOPIC = "org.egov.core.notification.email";

    @Mock
    private Producer producer;

    @Mock
    private ServiceRequestRepository serviceRequestRepository;

    @Mock
    private WorKflowRepository workflowRepository;

    @Mock
    private UserService userService;

    @Mock
    private MDMSService mdmsService;

    @Mock
    private EscalationUtil escalationUtil;

    private WorkflowConfig config;
    private WorkflowNotificationService notificationService;
    private WorkflowReminderService reminderService;

    @BeforeEach
    void setUp() {
        config = WorkflowConfig.builder()
                .smsNotifTopic(SMS_TOPIC)
                .emailNotifTopic(EMAIL_TOPIC)
                .isSmsNotificationEnabled(true)
                .isEmailNotificationEnabled(true)
                .isAssignmentSmsEnabled(true)
                .isAssignmentEmailEnabled(true)
                .isReminderEnabled(true)
                .isReminderSmsEnabled(true)
                .isReminderEmailEnabled(true)
                .isReminderDigestEnabled(true)
                .smsTemplateId("EG_WF_ASSIGNEE_MSG")
                .emailTemplateId("EG_WF_ASSIGNEE_EMAIL")
                .smsDigestTemplateId("EG_WF_DIGEST_MSG")
                .emailDigestTemplateId("EG_WF_DIGEST_EMAIL")
                .emailDigestCitizenTemplateId("EG_WF_DIGEST_EMAIL_CITIZEN")
                .stateLevelTenantId("pb")
                .isLocalizationStateLevel(true)
                .fallbackLocale("en_IN")
                .localizationModule("rainmaker-workflow")
                .employeePortalUrl("https://mseva-dev.lgpunjab.gov.in/digit-ui/employee/user/login")
                .citizenPortalUrl("https://mseva-dev.lgpunjab.gov.in/digit-ui/citizen/login")
                .build();

        notificationService = new WorkflowNotificationService();
        ReflectionTestUtils.setField(notificationService, "config", config);
        ReflectionTestUtils.setField(notificationService, "producer", producer);
        ReflectionTestUtils.setField(notificationService, "serviceRequestRepository", serviceRequestRepository);
        ReflectionTestUtils.setField(notificationService, "mapper", new ObjectMapper());

        reminderService = new WorkflowReminderService();
        ReflectionTestUtils.setField(reminderService, "config", config);
        ReflectionTestUtils.setField(reminderService, "notificationService", notificationService);
        ReflectionTestUtils.setField(reminderService, "workflowRepository", workflowRepository);
        ReflectionTestUtils.setField(reminderService, "userService", userService);
        ReflectionTestUtils.setField(reminderService, "mdmsService", mdmsService);
        ReflectionTestUtils.setField(reminderService, "escalationUtil", escalationUtil);

        lenient().when(serviceRequestRepository.fetchResult(any(StringBuilder.class), any()))
                .thenReturn(localizationPayload());
    }

    @Test
    void testChannelTogglesDefaultToFalseWhenUnset() {
        config.setIsSmsNotificationEnabled(null);
        config.setIsEmailNotificationEnabled(null);
        config.setIsAssignmentSmsEnabled(null);
        config.setIsAssignmentEmailEnabled(null);
        config.setIsReminderEnabled(null);
        config.setIsReminderSmsEnabled(null);
        config.setIsReminderEmailEnabled(null);

        assertFalse(notificationService.isAssignmentSmsEnabled());
        assertFalse(notificationService.isAssignmentEmailEnabled());
        assertFalse(notificationService.isReminderSmsEnabled());
        assertFalse(notificationService.isReminderEmailEnabled());

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(buildTransition()));
        WorkflowReminderResponse response = reminderService.triggerDailyReminders(
                WorkflowReminderRequest.builder().requestInfo(new RequestInfo()).async(false).build());

        assertEquals("DISABLED", response.getStatus());
        verify(serviceRequestRepository, never()).fetchResult(any(StringBuilder.class), any());
        verify(workflowRepository, never()).getActiveWorkloadSummary(any());
        verify(producer, never()).push(any(), any());
    }

    @Test
    void testAssignmentSmsOnlyWhenAssignmentEmailDisabled() {
        config.setIsAssignmentSmsEnabled(true);
        config.setIsAssignmentEmailEnabled(false);

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(buildTransition()));

        verify(producer, times(1)).push(eq(SMS_TOPIC), any(SMSRequest.class));
        verify(producer, never()).push(eq(EMAIL_TOPIC), any(EmailRequest.class));
    }

    @Test
    void testAssignmentEmailOnlyWhenAssignmentSmsDisabled() {
        config.setIsAssignmentSmsEnabled(false);
        config.setIsAssignmentEmailEnabled(true);

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(buildTransition()));

        verify(producer, never()).push(eq(SMS_TOPIC), any(SMSRequest.class));
        verify(producer, times(1)).push(eq(EMAIL_TOPIC), any(EmailRequest.class));
    }

    @Test
    void testAssignmentSkipsLocalizationWhenBothAssignmentChannelsDisabled() {
        config.setIsAssignmentSmsEnabled(false);
        config.setIsAssignmentEmailEnabled(false);

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(buildTransition()));

        verify(serviceRequestRepository, never()).fetchResult(any(StringBuilder.class), any());
        verify(producer, never()).push(any(), any());
    }

    @Test
    void testGlobalChannelFlagsOverridePerFeatureFlags() {
        config.setIsSmsNotificationEnabled(false);
        config.setIsEmailNotificationEnabled(true);
        config.setIsAssignmentSmsEnabled(true);
        config.setIsReminderSmsEnabled(true);

        assertFalse(notificationService.isAssignmentSmsEnabled());
        assertFalse(notificationService.isReminderSmsEnabled());
        assertTrue(notificationService.isAssignmentEmailEnabled());
        assertTrue(notificationService.isReminderEmailEnabled());

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(buildTransition()));
        notificationService.sendWorkloadDigestNotification(
                new RequestInfo(), buildAssignee(), buildDigest(),
                "Dear {1}, {2} pending across {3} services.", "<html>{assigneeName} {totalApplications}</html>");

        verify(producer, never()).push(eq(SMS_TOPIC), any());
        verify(producer, times(2)).push(eq(EMAIL_TOPIC), any(EmailRequest.class));
    }

    @Test
    void testReminderChannelsIndependentFromAssignmentChannels() {
        config.setIsAssignmentSmsEnabled(false);
        config.setIsAssignmentEmailEnabled(true);
        config.setIsReminderSmsEnabled(true);
        config.setIsReminderEmailEnabled(false);

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(buildTransition()));
        notificationService.sendReminderNotificationForProcessInstance(
                new RequestInfo(), buildProcessInstance(),
                "Dear {1}, {2} ({3}) assigned by {4} status {5}.",
                "<html>{businessId}</html>");

        verify(producer, times(1)).push(eq(EMAIL_TOPIC), any(EmailRequest.class));
        verify(producer, times(1)).push(eq(SMS_TOPIC), any(SMSRequest.class));
    }

    @Test
    void testDigestHonorsReminderChannelTogglesIndependently() {
        config.setIsAssignmentSmsEnabled(true);
        config.setIsAssignmentEmailEnabled(true);
        config.setIsReminderSmsEnabled(false);
        config.setIsReminderEmailEnabled(true);

        notificationService.sendWorkloadDigestNotification(
                new RequestInfo(), buildAssignee(), buildDigest(),
                "Dear {1}, {2} pending across {3} services.", "<html>{assigneeName} {totalApplications}</html>");

        verify(producer, never()).push(eq(SMS_TOPIC), any());
        verify(producer, times(1)).push(eq(EMAIL_TOPIC), any(EmailRequest.class));
    }

    @Test
    void testReminderJobReturnsDisabledWhenBothReminderChannelsDisabled() {
        config.setIsReminderEnabled(true);
        config.setIsReminderSmsEnabled(false);
        config.setIsReminderEmailEnabled(false);

        WorkflowReminderRequest request = WorkflowReminderRequest.builder()
                .requestInfo(new RequestInfo())
                .async(false)
                .build();

        WorkflowReminderResponse response = reminderService.triggerDailyReminders(request);
        assertEquals("DISABLED", response.getStatus());
        assertEquals(0, reminderService.executeWorkloadDigestJob(request));
        assertEquals(0, reminderService.executeIndividualReminderJob(request));
        verify(workflowRepository, never()).getActiveWorkloadSummary(any());
    }

    @Test
    void testTransitionSkipsTestingTenantAndTestingSubTenant() {
        ProcessInstance testingPi = buildProcessInstance();
        testingPi.setTenantId("PB.TESTING");
        ProcessStateAndAction psa1 = new ProcessStateAndAction();
        psa1.setProcessInstanceFromRequest(testingPi);

        ProcessInstance testingZeroPi = buildProcessInstance();
        testingZeroPi.setTenantId("pb.testing.zero");
        ProcessStateAndAction psa2 = new ProcessStateAndAction();
        psa2.setProcessInstanceFromRequest(testingZeroPi);

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Arrays.asList(psa1, psa2));

        verify(serviceRequestRepository, never()).fetchResult(any(StringBuilder.class), any());
        verify(producer, never()).push(any(), any());
    }

    @Test
    void testTransitionSkipsTestingUlbEmployeeButNotifiesRealUlbEmployee() {
        User testingByTenant = buildAssignee();
        testingByTenant.setUuid("test-emp-1");
        testingByTenant.setTenantId("pb.testing");
        testingByTenant.setEmailId("testing-emp1@example.gov.in");

        User testingByRolesOnly = buildAssignee();
        testingByRolesOnly.setUuid("test-emp-2");
        testingByRolesOnly.setTenantId("pb");
        testingByRolesOnly.setRoles(Collections.singletonList(Role.builder().code("WS_CLERK").tenantId("pb.testing").build()));
        testingByRolesOnly.setEmailId("testing-emp2@example.gov.in");

        User realEmployee = buildAssignee();
        realEmployee.setUuid("real-emp-1");
        realEmployee.setTenantId("pb.amritsar");
        realEmployee.setRoles(Arrays.asList(
                Role.builder().code("WS_CLERK").tenantId("pb.amritsar").build(),
                Role.builder().code("WS_CLERK").tenantId("pb.testing").build()));
        realEmployee.setMobileNumber("9999988888");
        realEmployee.setEmailId("real-emp@example.gov.in");

        ProcessInstance pi = buildProcessInstance();
        pi.setTenantId("pb.amritsar");
        pi.setAssignes(Arrays.asList(testingByTenant, testingByRolesOnly, realEmployee));
        ProcessStateAndAction psa = new ProcessStateAndAction();
        psa.setProcessInstanceFromRequest(pi);

        notificationService.sendWorkflowTransitionNotification(
                new RequestInfo(), Collections.singletonList(psa));

        ArgumentCaptor<SMSRequest> smsCaptor = ArgumentCaptor.forClass(SMSRequest.class);
        ArgumentCaptor<EmailRequest> emailCaptor = ArgumentCaptor.forClass(EmailRequest.class);
        verify(producer, times(1)).push(eq(SMS_TOPIC), smsCaptor.capture());
        verify(producer, times(1)).push(eq(EMAIL_TOPIC), emailCaptor.capture());
        assertEquals("9999988888", smsCaptor.getValue().getMobileNumber());
        assertEquals(Collections.singleton("real-emp@example.gov.in"), emailCaptor.getValue().getEmail().getEmailTo());
    }

    @Test
    void testDigestSkipsTestingEmployeeAndStripsTestingTenantFromMixedDigest() {
        User testingEmp = buildAssignee();
        testingEmp.setTenantId("pb.testing");

        UserWorkloadDigest onlyTestingDigest = UserWorkloadDigest.builder()
                .userUuid("test-emp")
                .tenantId("pb.testing")
                .build();
        onlyTestingDigest.addServiceSla("WS", "pb.testing", 2, 1, 1, 0);

        notificationService.sendWorkloadDigestNotification(
                new RequestInfo(), testingEmp, onlyTestingDigest,
                "Dear {1}, {2} pending across {3} services.",
                "<html>{1} {2} {4}</html>");
        verify(producer, never()).push(any(), any());

        User realEmp = buildAssignee();
        realEmp.setTenantId("pb.amritsar");
        notificationService.sendWorkloadDigestNotification(
                new RequestInfo(), realEmp, onlyTestingDigest,
                "Dear {1}, {2} pending across {3} services.",
                "<html>{1} {2} {4}</html>");
        verify(producer, never()).push(any(), any());

        UserWorkloadDigest mixedDigest = UserWorkloadDigest.builder()
                .userUuid("real-emp")
                .tenantId("pb.testing")
                .build();
        mixedDigest.addServiceSla("WS", "pb.testing", 2, 0, 1, 1);
        mixedDigest.addServiceSla("WS", "pb.amritsar", 3, 2, 1, 0);

        notificationService.sendWorkloadDigestNotification(
                new RequestInfo(), realEmp, mixedDigest,
                "Dear {1}, {2} pending across {3} services.",
                "<html>{1} | Total:{2} | {4}</html>");

        ArgumentCaptor<SMSRequest> smsCaptor = ArgumentCaptor.forClass(SMSRequest.class);
        ArgumentCaptor<EmailRequest> emailCaptor = ArgumentCaptor.forClass(EmailRequest.class);
        verify(producer, times(1)).push(eq(SMS_TOPIC), smsCaptor.capture());
        verify(producer, times(1)).push(eq(EMAIL_TOPIC), emailCaptor.capture());
        assertTrue(smsCaptor.getValue().getMessage().contains("3 pending"));
        assertFalse(emailCaptor.getValue().getEmail().getBody().contains("Testing"));
        assertTrue(emailCaptor.getValue().getEmail().getBody().contains("Amritsar"));
        assertTrue(emailCaptor.getValue().getEmail().getBody().contains("Total:3"));
    }

    @Test
    void testReminderJobAndQueryBuilderExcludeTestingTenant() {
        assertTrue(config.isExcludedNotificationTenant("pb.testing"));
        assertTrue(config.isExcludedNotificationTenant("PB.TESTING"));
        assertTrue(config.isExcludedNotificationTenant("pb.testing.zero"));
        assertFalse(config.isExcludedNotificationTenant("pb.testing2"));
        assertFalse(config.isExcludedNotificationTenant("pb.amritsar"));

        WorkflowQueryBuilder queryBuilder = new WorkflowQueryBuilder(config);
        List<Object> params = new ArrayList<>();
        String sql = queryBuilder.getActiveWorkloadSummaryQuery(
                ProcessInstanceReminderCriteria.builder().tenantId("pb").build(), params);
        assertTrue(sql.contains("COALESCE(LOWER(pi.tenantid), '') != ?"));
        assertTrue(sql.contains("COALESCE(LOWER(pi.tenantid), '') NOT LIKE ?"));
        assertTrue(params.contains("pb.testing"));
        assertTrue(params.contains("pb.testing.%"));

        lenient().when(escalationUtil.getTenantIds(any())).thenReturn(Arrays.asList("pb.testing", "pb.amritsar"));
        int explicitTestingSent = reminderService.executeIndividualReminderJob(
                WorkflowReminderRequest.builder().requestInfo(new RequestInfo()).tenantId("pb.testing").build());
        assertEquals(0, explicitTestingSent);
        verify(workflowRepository, never()).getActiveAssignedProcessInstanceIds(any());

        reminderService.executeIndividualReminderJob(
                WorkflowReminderRequest.builder().requestInfo(new RequestInfo()).tenantId("pb").build());
        ArgumentCaptor<ProcessInstanceReminderCriteria> criteriaCaptor =
                ArgumentCaptor.forClass(ProcessInstanceReminderCriteria.class);
        verify(workflowRepository, times(1)).getActiveAssignedProcessInstanceIds(criteriaCaptor.capture());
        assertEquals("pb.amritsar", criteriaCaptor.getValue().getTenantId());
    }

    @Test
    void testReminderQueriesFilterActiveUsersOnly() {
        WorkflowQueryBuilder queryBuilder = new WorkflowQueryBuilder(config);
        ProcessInstanceReminderCriteria criteria = ProcessInstanceReminderCriteria.builder()
                .tenantId("pb.amritsar")
                .limit(50)
                .build();

        String digestSql = queryBuilder.getActiveWorkloadSummaryQuery(criteria, new ArrayList<>());
        assertTrue(digestSql.contains("INNER JOIN eg_user u ON u.uuid = COALESCE(NULLIF(asg.assignee, ''), NULLIF(pi.assignee, '')) AND u.active = true"));

        String idsSql = queryBuilder.getActiveAssignedProcessInstanceIdsQuery(criteria, new ArrayList<>());
        assertTrue(idsSql.contains("INNER JOIN eg_user u ON u.uuid = asg.assignee"));
        assertTrue(idsSql.contains("u.active = true"));

        String countSql = queryBuilder.getActiveAssignedProcessInstanceCountQuery(criteria, new ArrayList<>());
        assertTrue(countSql.contains("INNER JOIN eg_user u ON u.uuid = asg.assignee"));
        assertTrue(countSql.contains("u.active = true"));
    }

    private User buildAssignee() {
        User user = User.builder().uuid("assignee-1").build();
        user.setName("Test Officer");
        user.setMobileNumber("9876543210");
        user.setEmailId("officer@example.gov.in");
        user.setType("EMPLOYEE");
        return user;
    }

    private ProcessInstance buildProcessInstance() {
        return ProcessInstance.builder()
                .id("pi-1")
                .tenantId("pb.amritsar")
                .businessService("WS")
                .moduleName("WS")
                .businessId("WS-101")
                .action("FORWARD")
                .state(State.builder().state("PENDING_AT_VERIFIER").applicationStatus("PENDING").build())
                .assignes(Collections.singletonList(buildAssignee()))
                .build();
    }

    private ProcessStateAndAction buildTransition() {
        ProcessStateAndAction psa = new ProcessStateAndAction();
        psa.setProcessInstanceFromRequest(buildProcessInstance());
        return psa;
    }

    private UserWorkloadDigest buildDigest() {
        UserWorkloadDigest digest = UserWorkloadDigest.builder().userUuid("assignee-1").tenantId("pb.amritsar").build();
        digest.addServiceSla("WS", "pb.amritsar", 3, 1, 1, 1);
        return digest;
    }

    private Map<String, Object> localizationPayload() {
        Map<String, Object> smsMsg = new HashMap<>();
        smsMsg.put("code", "EG_WF_ASSIGNEE_MSG");
        smsMsg.put("message", "Dear {1}, application {2} in {3} assigned by {4} status {5}.");

        Map<String, Object> emailMsg = new HashMap<>();
        emailMsg.put("code", "EG_WF_ASSIGNEE_EMAIL");
        emailMsg.put("message", "<html>Application {businessId} status {status}</html>");

        List<Map<String, Object>> messages = java.util.Arrays.asList(smsMsg, emailMsg);
        Map<String, Object> payload = new HashMap<>();
        payload.put("messages", messages);
        return payload;
    }
}
