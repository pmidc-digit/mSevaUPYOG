package org.egov.wf.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.*;
import org.egov.tracer.config.TracerConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import org.apache.commons.lang3.StringUtils;



@Import({TracerConfiguration.class})
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Component
public class WorkflowConfig {



    @Value("${app.timezone}")
    private String timeZone;

    @PostConstruct
    public void initialize() {
        TimeZone.setDefault(TimeZone.getTimeZone(timeZone));
    }

    @Bean
    @Autowired
    public MappingJackson2HttpMessageConverter jacksonConverter(ObjectMapper objectMapper) {
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);
        return converter;
    }


    @Value("${egov.wf.default.limit}")
    private Integer defaultLimit;

    @Value("${egov.wf.default.offset}")
    private Integer defaultOffset;

    @Value("${egov.wf.max.limit}")
    private Integer maxSearchLimit;

    @Value("${persister.save.transition.wf.topic}")
    private String saveTransitionTopic;

    @Value("${persister.save.businessservice.wf.topic}")
    private String saveBusinessServiceTopic;

    @Value("${persister.update.businessservice.wf.topic}")
    private String updateBusinessServiceTopic;

    @Value("${persister.save.auto.skip.state.topic}")
    private String saveAutoSkipStateTopic;

    @Value("${persister.update.auto.skip.state.topic}")
    private String updateAutoSkipStateTopic;

    @Value("${persister.save.autojumpconfig.topic:save-obpas-auto-jump-config}")
    private String saveAutoJumpConfigTopic;

    @Value("${persister.update.autojumpconfig.topic:update-obpas-auto-jump-config}")
    private String updateAutoJumpConfigTopic;


    //MDMS
    @Value("${egov.mdms.host}")
    private String mdmsHost;

    @Value("${egov.mdms.search.endpoint}")
    private String mdmsEndPoint;


    //User
    @Value("${egov.user.host}")
    private String userHost;

    @Value("${egov.user.search.endpoint}")
    private String userSearchEndpoint;

    @Value("${egov.wf.inbox.assignedonly}")
    private Boolean assignedOnly;


    // Statelevel tenantId required for escalation
    @Value("${egov.statelevel.tenantid}")
    private String stateLevelTenantId;

    @Value("${egov.wf.escalation.batch.size}")
    private Integer escalationBatchSize;

    // Notification
    @Value("${kafka.topics.notification.sms:egov.core.notification.sms}")
    private String smsNotifTopic;

    @Value("${kafka.topics.notification.email:org.egov.core.notification.email}")
    private String emailNotifTopic;

    @Value("${notification.sms.enabled:false}")
    private Boolean isSmsNotificationEnabled;

    @Value("${notification.email.enabled:false}")
    private Boolean isEmailNotificationEnabled;

    @Value("${notification.assignment.sms.enabled:false}")
    private Boolean isAssignmentSmsEnabled;

    @Value("${notification.assignment.email.enabled:false}")
    private Boolean isAssignmentEmailEnabled;

    @Value("${notification.employee.portal.url:https://mseva-dev.lgpunjab.gov.in/digit-ui/employee/user/login}")
    private String employeePortalUrl;

    @Value("${notification.citizen.portal.url:https://mseva-dev.lgpunjab.gov.in/digit-ui/citizen/login}")
    private String citizenPortalUrl;

    @Value("${notification.sms.template.id:EG_WF_ASSIGNEE_MSG}")
    private String smsTemplateId;

    @Value("${notification.email.template.id:EG_WF_ASSIGNEE_EMAIL}")
    private String emailTemplateId;

    // Localization
    @Value("${egov.localization.host:https://dev.digit.org/}")
    private String localizationHost;

    @Value("${egov.localization.context.path:localization/messages/v1}")
    private String localizationContextPath;

    @Value("${egov.localization.search.endpoint:/_search}")
    private String localizationSearchEndpoint;

    @Value("${egov.localization.statelevel:true}")
    private Boolean isLocalizationStateLevel;

    @Value("${egov.localization.fallback.locale:en_IN}")
    private String fallbackLocale;

    @Value("${egov.localization.module:rainmaker-workflow}")
    private String localizationModule;

    // Daily Reminder Notification Configuration & Load Protection
    @Value("${egov.wf.reminder.enabled:false}")
    private Boolean isReminderEnabled;

    @Value("${egov.wf.reminder.sms.enabled:false}")
    private Boolean isReminderSmsEnabled;

    @Value("${egov.wf.reminder.email.enabled:false}")
    private Boolean isReminderEmailEnabled;

    @Value("${egov.wf.reminder.batch.size:50}")
    private Integer reminderBatchSize;

    @Value("${egov.wf.reminder.batch.delay.ms:100}")
    private Long reminderBatchDelayMs;

    @Value("${egov.wf.reminder.tenant.delay.ms:500}")
    private Long reminderTenantDelayMs;

    @Value("${egov.wf.reminder.max.per.user:1}")
    private Integer reminderMaxPerUser;

    @Value("${egov.wf.reminder.per.business.service:false}")
    private Boolean reminderPerBusinessService;

    // Consolidated Workload Digest Templates
    @Value("${notification.sms.digest.template.id:EG_WF_DIGEST_MSG}")
    private String smsDigestTemplateId;

    @Value("${notification.email.digest.template.id:EG_WF_DIGEST_EMAIL}")
    private String emailDigestTemplateId;

    @Value("${notification.email.digest.citizen.template.id:EG_WF_DIGEST_EMAIL_CITIZEN}")
    private String emailDigestCitizenTemplateId;

    @Value("${notification.excluded.tenants:pb.testing}")
    @Builder.Default
    private String excludedNotificationTenants = "pb.testing";

    @Value("${egov.wf.reminder.digest.enabled:true}")
    private Boolean isReminderDigestEnabled;

    @Value("${egov.wf.reminder.sla.completing.hours:48}")
    private Long reminderSlaCompletingHours;

    @Value("${egov.wf.reminder.lock.timeout.minutes:15}")
    private Long reminderLockTimeoutMinutes;

    @Value("${egov.wf.reminder.citizen.sla.passed.max.days:2}")
    private Integer reminderCitizenSlaPassedMaxDays;

    @Value("${egov.wf.reminder.citizen.sla.passed.max.hours:48}")
    private Long reminderCitizenSlaPassedMaxHours;

    /**
     * Parses the comma-separated list of tenants excluded from workflow notifications.
     * Returns "pb.testing" by default when unset, or an empty list if explicitly configured blank.
     */
    public List<String> getExcludedNotificationTenantList() {
        if (excludedNotificationTenants == null) {
            return Collections.singletonList("pb.testing");
        }
        if (StringUtils.isBlank(excludedNotificationTenants)) {
            return Collections.emptyList();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String token : excludedNotificationTenants.split(",")) {
            String trimmed = StringUtils.trimToEmpty(token).toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                normalized.add(trimmed);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(normalized));
    }

    /**
     * Returns true when the given tenantId matches an excluded tenant or is a sub-tenant under it.
     */
    public boolean isExcludedNotificationTenant(String tenantId) {
        if (StringUtils.isBlank(tenantId)) {
            return false;
        }
        String normalizedTenant = tenantId.trim().toLowerCase(Locale.ROOT);
        for (String excluded : getExcludedNotificationTenantList()) {
            if (normalizedTenant.equals(excluded) || normalizedTenant.startsWith(excluded + ".")) {
                return true;
            }
        }
        return false;
    }
}
