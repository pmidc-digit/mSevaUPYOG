package org.egov.web.notification.mail.service;

import org.egov.web.notification.mail.config.EmailProperties;
import org.egov.web.notification.mail.consumer.contract.Email;
import org.egov.web.notification.mail.consumer.contract.EmailAttachment;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import javax.mail.Address;
import javax.mail.Message;
import javax.mail.Session;
import javax.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.Properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class ExternalEmailServiceFileAttachmentTest {

    private JavaMailSenderImpl nicOtpSender;
    private JavaMailSenderImpl nicSmtpsgwSender;
    private JavaMailSenderImpl gmailSender;
    private EmailProperties emailProperties;
    private ExternalEmailService externalEmailService;

    @Before
    public void setUp() {
        nicOtpSender = mock(JavaMailSenderImpl.class);
        nicSmtpsgwSender = mock(JavaMailSenderImpl.class);
        gmailSender = mock(JavaMailSenderImpl.class);
        emailProperties = mock(EmailProperties.class);

        when(emailProperties.isNicMailEnabled()).thenReturn(false);
        when(emailProperties.getGmailSenderFrom()).thenReturn("noreply@example.com");
        when(gmailSender.getHost()).thenReturn("smtp.gmail.com");
        when(gmailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));

        externalEmailService = new ExternalEmailService(nicOtpSender, nicSmtpsgwSender, gmailSender, emailProperties);
    }

    @Test
    public void testSendEmailWithBase64FileAttachmentUsesMimeMessageEvenWhenNotHtml() {
        String encoded = Base64.getEncoder().encodeToString("col1\r\nval1\r\n".getBytes(StandardCharsets.UTF_8));
        EmailAttachment attachment = EmailAttachment.builder()
                .fileName("report.csv")
                .mimeType("text/csv")
                .base64Content(encoded)
                .build();

        Email email = Email.builder()
                .emailTo(Collections.singleton("user@example.com"))
                .subject("Report")
                .body("Please find attached report.")
                .isHTML(false)
                .fileAttachments(Collections.singletonList(attachment))
                .build();

        externalEmailService.sendEmail(email);

        verify(gmailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    public void testMailToOverrideRedirectsToAndClearsCcAndBcc() throws Exception {
        when(emailProperties.isMailToOverrideEnabled()).thenReturn(true);
        when(emailProperties.getMailToOverride()).thenReturn("msevasupport@gmail.com");

        Email email = Email.builder()
                .emailTo(Collections.singleton("original@example.com"))
                .emailCc(Collections.singleton("cc@example.com"))
                .emailBcc(Collections.singleton("bcc@example.com"))
                .subject("Test")
                .body("Body")
                .isHTML(true)
                .build();

        externalEmailService.sendEmail(email);

        verify(gmailSender, times(1)).send(any(MimeMessage.class));
        assertEquals(Collections.singleton("msevasupport@gmail.com"), email.getEmailTo());
        assertNull(email.getEmailCc());
        assertNull(email.getEmailBcc());
    }
}
