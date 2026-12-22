package org.egov.report.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Direct or URL-based attachment metadata matching egov-notification-mail.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmailAttachment {

    private String url;
    private String contentId;
    private String mimeType;
    private String fileName;
    private String base64Content;
}
