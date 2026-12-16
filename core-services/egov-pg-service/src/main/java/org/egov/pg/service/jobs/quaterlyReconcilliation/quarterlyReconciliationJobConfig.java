package org.egov.pg.service.jobs.quaterlyReconcilliation;



import org.egov.pg.config.AppProperties;
import org.quartz.JobDetail;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.quartz.CronTriggerFactoryBean;
import org.springframework.scheduling.quartz.JobDetailFactoryBean;

/**
 * Scheduled to run quarterly reconciliation job
 */
@Configuration
public class quarterlyReconciliationJobConfig {

    @Autowired
    private AppProperties appProperties;

    @Bean
    JobDetailFactoryBean quarterlyReconciliationJobDetail() {
        JobDetailFactoryBean jobDetailFactory = new JobDetailFactoryBean();
        jobDetailFactory.setJobClass(quarterlyreconcilejob.class);
        jobDetailFactory.setName("quarterlyReconciliationJob"); // Unique job name
        jobDetailFactory.setGroup("status-update"); // Group name
        jobDetailFactory.setDurability(true); // Ensure job durability
        return jobDetailFactory;
    }

    @Bean
    CronTriggerFactoryBean quarterlyReconciliationTrigger(JobDetail quarterlyReconciliationJobDetail) {
        CronTriggerFactoryBean triggerFactory = new CronTriggerFactoryBean();
        triggerFactory.setJobDetail(quarterlyReconciliationJobDetail);
//        triggerFactory.setCronExpression("0 0 0 ? * SAT"); // Every Saturday at 12:00 AM
//        triggerFactory.setCronExpression("0 0/1 * * * ?"); // Cron expression (every 5 minutes as an example)
//        triggerFactory.setCronExpression("0 * * * * ?");
//            triggerFactory.setCronExpression("0 0 * * * ?"); // every hour
        triggerFactory.setCronExpression(appProperties.getQuarterReconJobExpression()); // Cron expression
        // Delay start by 2 minutes
      //  triggerFactory.setStartTime(new Date(System.currentTimeMillis() + 2 * 60 * 1000)); // Current time + 2 minutes
        triggerFactory.setName("quarterlyReconciliationTrigger"); // Unique trigger name
        triggerFactory.setGroup("status-update");
        return triggerFactory;
    }
    
}
