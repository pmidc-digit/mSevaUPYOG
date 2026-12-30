package org.egov.report.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;

/**
 * Email payload contract matching egov-notification-mail.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Email {

    private Set<String> emailTo;
    private Set<String> emailCc;
    private Set<String> emailBcc;
    private String subject;
    private String body;

    @JsonProperty("isHTML")
    private boolean isHTML;

    @JsonProperty("attachments")
    private List<String> attachments;

    @JsonProperty("inlineAttachments")
    private List<EmailAttachment> inlineAttachments;

    @JsonProperty("fileAttachments")
    private List<EmailAttachment> fileAttachments;
}
