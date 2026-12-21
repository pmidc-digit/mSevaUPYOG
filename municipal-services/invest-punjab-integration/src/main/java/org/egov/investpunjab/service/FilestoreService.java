package org.egov.investpunjab.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.investpunjab.config.InvestPunjabConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
public class FilestoreService {

    private final InvestPunjabConfiguration config;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Autowired
    public FilestoreService(InvestPunjabConfiguration config,
                            RestTemplate restTemplate,
                            ObjectMapper objectMapper) {
        this.config = config;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Calls eGov Filestore URL API to resolve a downloadable/viewable file URL for a given fileStoreId.
     *
     * @param tenantId    ULB tenant ID (e.g. "pb.amritsar")
     * @param fileStoreId FileStore UUID
     * @return Resolved file URL, or null if unavailable
     */
    public String getFileUrl(String tenantId, String fileStoreId) {
        if (StringUtils.isBlank(tenantId) || StringUtils.isBlank(fileStoreId)) {
            return null;
        }

        String trimmedTenant = tenantId.trim();
        String trimmedFileStoreId = fileStoreId.trim();
        String url = UriComponentsBuilder
                .fromHttpUrl(joinUrl(config.getFilestoreHost(), config.getFilestoreUrlEndpoint()))
                .queryParam("tenantId", trimmedTenant)
                .queryParam("fileStoreIds", trimmedFileStoreId)
                .toUriString();

        try {
            log.info("Calling Filestore URL API: {}", url);
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            String body = response.getBody();
            if (StringUtils.isBlank(body)) {
                log.warn("Filestore URL API returned empty body for fileStoreId: {}", trimmedFileStoreId);
                return null;
            }

            JsonNode root = objectMapper.readTree(body);
            // Primary format: { "fileStoreIds": [ { "id": "...", "url": "..." } ] }
            JsonNode fileStoreIdsNode = root.get("fileStoreIds");
            if (fileStoreIdsNode != null && fileStoreIdsNode.isArray() && fileStoreIdsNode.size() > 0) {
                JsonNode urlNode = fileStoreIdsNode.get(0).get("url");
                if (urlNode != null && !urlNode.isNull() && StringUtils.isNotBlank(urlNode.asText())) {
                    String resolvedUrl = urlNode.asText().trim();
                    log.info("Resolved Filestore clearanceFile URL: {}", resolvedUrl);
                    return resolvedUrl;
                }
            }

            // Secondary format: { "<fileStoreId>": "<url>" }
            JsonNode directNode = root.get(trimmedFileStoreId);
            if (directNode != null && !directNode.isNull() && StringUtils.isNotBlank(directNode.asText())) {
                String resolvedUrl = directNode.asText().trim();
                log.info("Resolved Filestore clearanceFile URL (direct key): {}", resolvedUrl);
                return resolvedUrl;
            }

            log.warn("No URL found in Filestore response for fileStoreId: {}", trimmedFileStoreId);
        } catch (Exception e) {
            log.warn("Failed to fetch Filestore URL for tenantId: {}, fileStoreId: {}. Falling back to NA. Reason: {}",
                    trimmedTenant, trimmedFileStoreId, e.getMessage());
        }
        return null;
    }

    /**
     * Fallback 1: Calls tl-services _search API to fetch fileStoreId when it is missing from the Kafka event.
     *
     * @param tenantId          ULB tenant ID
     * @param applicationNumber TL application number
     * @param requestInfoNode   RequestInfo from the Kafka event (falls back to SYSTEM userInfo if null)
     * @return fileStoreId if present, otherwise null
     */
    public String fetchTlFileStoreId(String tenantId, String applicationNumber, JsonNode requestInfoNode) {
        if (StringUtils.isBlank(tenantId) || StringUtils.isBlank(applicationNumber)) {
            return null;
        }

        String url = UriComponentsBuilder
                .fromHttpUrl(joinUrl(config.getTlHost(), config.getTlSearchEndpoint()))
                .queryParam("tenantId", tenantId.trim())
                .queryParam("applicationNumber", applicationNumber.trim())
                .toUriString();

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> bodyMap = new HashMap<>();
            bodyMap.put("RequestInfo", buildValidRequestInfo(requestInfoNode, tenantId.trim()));

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(bodyMap, headers);
            log.info("Calling TL Search API to resolve fileStoreId: {}", url);
            ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);

            if (StringUtils.isBlank(response.getBody())) {
                return null;
            }

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode licenses = root.has("Licenses") ? root.get("Licenses") : root.get("licenses");
            if (licenses != null && licenses.isArray() && licenses.size() > 0) {
                JsonNode fsNode = licenses.get(0).get("fileStoreId");
                if (fsNode != null && !fsNode.isNull()) {
                    String fsId = fsNode.asText();
                    if (StringUtils.isNotBlank(fsId) && !"null".equalsIgnoreCase(fsId.trim())) {
                        log.info("Fetched fileStoreId {} from TL Search API for applicationNumber: {}",
                                fsId.trim(), applicationNumber);
                        return fsId.trim();
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to fetch fileStoreId from TL Search API for applicationNumber: {}. Reason: {}",
                    applicationNumber, e.getMessage());
        }
        return null;
    }

    /**
     * Fallback 2: Calls pdf-service to generate/retrieve the TL certificate fileStoreId when TL DB has null.
     *
     * @param tenantId        ULB tenant ID
     * @param requestInfoNode RequestInfo from Kafka event
     * @param licenseNode     TradeLicense JSON node from Kafka event
     * @return fileStoreId if generated, otherwise null
     */
    public String generateTlCertificateFileStoreId(String tenantId, JsonNode requestInfoNode, JsonNode licenseNode) {
        if (StringUtils.isBlank(tenantId) || licenseNode == null || licenseNode.isNull()) {
            return null;
        }

        String url = UriComponentsBuilder
                .fromHttpUrl(joinUrl(config.getPdfServiceHost(), config.getPdfServiceCreateEndpoint()))
                .queryParam("tenantId", tenantId.trim())
                .queryParam("key", config.getPdfServiceTlKey())
                .toUriString();

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> bodyMap = new HashMap<>();
            bodyMap.put("RequestInfo", buildValidRequestInfo(requestInfoNode, tenantId.trim()));
            bodyMap.put("Licenses", Collections.singletonList(licenseNode));

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(bodyMap, headers);
            log.info("Calling PDF Service to generate TL certificate fileStoreId: {}", url);
            ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);

            if (StringUtils.isBlank(response.getBody())) {
                return null;
            }

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode idsNode = root.has("filestoreIds") ? root.get("filestoreIds") : root.get("fileStoreIds");
            if (idsNode != null && idsNode.isArray() && idsNode.size() > 0) {
                JsonNode firstId = idsNode.get(0);
                if (firstId != null && !firstId.isNull() && StringUtils.isNotBlank(firstId.asText())) {
                    String fsId = firstId.asText().trim();
                    log.info("Generated TL certificate fileStoreId {} from PDF Service", fsId);
                    return fsId;
                }
            }
        } catch (Exception e) {
            log.warn("Failed to generate TL certificate from PDF Service for tenantId: {}. Reason: {}",
                    tenantId, e.getMessage());
        }
        return null;
    }

    private Object buildValidRequestInfo(JsonNode requestInfoNode, String tenantId) {
        if (requestInfoNode != null && !requestInfoNode.isNull()
                && requestInfoNode.has("userInfo") && !requestInfoNode.get("userInfo").isNull()) {
            return requestInfoNode;
        }
        Map<String, Object> userInfo = new HashMap<>();
        userInfo.put("id", 1);
        userInfo.put("uuid", "system-invest-punjab");
        userInfo.put("type", "SYSTEM");
        userInfo.put("tenantId", tenantId);
        userInfo.put("roles", Collections.emptyList());

        Map<String, Object> reqInfo = new HashMap<>();
        reqInfo.put("apiId", "Rainmaker");
        reqInfo.put("userInfo", userInfo);
        return reqInfo;
    }

    private String joinUrl(String host, String endpoint) {
        String cleanHost = StringUtils.defaultString(host).trim().replaceAll("/+$", "");
        String cleanEndpoint = StringUtils.defaultString(endpoint).trim();
        if (!cleanEndpoint.startsWith("/")) {
            cleanEndpoint = "/" + cleanEndpoint;
        }
        return cleanHost + cleanEndpoint;
    }
}
