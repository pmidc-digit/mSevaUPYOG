package org.egov.wf.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.wf.config.WorkflowConfig;
import org.egov.wf.producer.Producer;
import org.egov.wf.repository.ServiceRequestRepository;
import org.egov.wf.repository.WorKflowRepository;
import org.egov.wf.util.EscalationUtil;
import org.egov.wf.web.models.EmailRequest;
import org.egov.wf.web.models.ProcessInstance;
import org.egov.wf.web.models.ProcessStateAndAction;
import org.egov.wf.web.models.SMSRequest;
import org.egov.wf.web.models.State;
import org.egov.wf.web.models.UserWorkloadDigest;
import org.egov.wf.web.models.WorkflowReminderRequest;
import org.egov.wf.web.models.WorkflowReminderResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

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
