package org.egov.user.web.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.response.ResponseInfo;
import org.egov.tracer.model.CustomException;
import org.egov.tracer.model.ServiceCallException;
import org.egov.user.config.UserServiceConstants;
import org.egov.user.domain.exception.DuplicateUserNameException;
import org.egov.user.domain.exception.InvalidNonLoggedInUserUpdatePasswordRequestException;
import org.egov.user.domain.exception.InvalidUpdatePasswordRequestException;
import org.egov.user.domain.exception.UserNotFoundException;
import org.egov.user.domain.service.UserService;
import org.egov.user.web.contract.LoggedInUserUpdatePasswordRequest;
import org.egov.user.web.contract.NonLoggedInUserUpdatePasswordRequest;
import org.egov.user.web.contract.UpdatePasswordResponse;
import org.egov.user.web.errorhandlers.ErrorHandler;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.common.exceptions.OAuth2Exception;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import lombok.extern.slf4j.Slf4j;

@RestController
@RequestMapping("password")
@Slf4j
public class PasswordController {

    private static final Pattern TENANT_PATTERN = Pattern.compile(UserServiceConstants.PATTERN_TENANT);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private UserService userService;

    public PasswordController(UserService userService) {
        this.userService = userService;
    }

    /**
     * end-point to update the password for loggedInUser
     *
     * @param request
     * @return
     */
    @PostMapping("/_update")
    public UpdatePasswordResponse updatePassword(@RequestBody @Valid LoggedInUserUpdatePasswordRequest request) {
        userService.updatePasswordForLoggedInUser(request.toDomain());
        return new UpdatePasswordResponse(ResponseInfo.builder().status(String.valueOf(HttpStatus.OK.value())).build());
    }

    /**
     * end-point to update the password for non logged in user
     *
     * @param request
     * @return
     */
    @PostMapping("/nologin/_update")
    public UpdatePasswordResponse updatePasswordForNonLoggedInUser(@RequestBody NonLoggedInUserUpdatePasswordRequest request) {
        if (request == null) {
            throw new OAuth2Exception("Request body cannot be null");
        }
        validateNoLoginRequestConstraints(request);

        try {
            userService.updatePasswordForNonLoggedInUser(request.toDomain(), request.getRequestInfo());
            return new UpdatePasswordResponse(ResponseInfo.builder().status(String.valueOf(HttpStatus.OK.value())).build());
        } catch (OAuth2Exception ex) {
            throw ex;
        } catch (InvalidNonLoggedInUserUpdatePasswordRequestException ex) {
            throw new OAuth2Exception(buildMissingFieldsMessage(ex.getModel()), ex);
        } catch (InvalidUpdatePasswordRequestException ex) {
            throw new OAuth2Exception("Password update is disabled for OTP-based login.", ex);
        } catch (UserNotFoundException ex) {
            log.warn("Non-logged-in password update failed: {}", ex.getMessage());
            throw new OAuth2Exception(buildUserLookupErrorMessage("User '%s' not found in tenant '%s'", request), ex);
        } catch (DuplicateUserNameException ex) {
            log.warn("Non-logged-in password update failed due to duplicate user for userName: {}, tenantId: {}",
                    request.getUserName(), request.getTenantId());
            throw new OAuth2Exception(buildUserLookupErrorMessage("Multiple users found for '%s' in tenant '%s'", request), ex);
        } catch (ServiceCallException ex) {
            log.warn("OTP service call failed during non-logged-in password update: {}", ex.getError());
            throw new OAuth2Exception(extractServiceCallMessage(ex.getError()), ex);
        } catch (CustomException ex) {
            throw new OAuth2Exception(extractCustomExceptionMessage(ex), ex);
        }
    }

    @ExceptionHandler(OAuth2Exception.class)
    public ResponseEntity<Map<String, Object>> handleOAuth2Exception(OAuth2Exception ex) {
        log.warn("OAuth2Exception in PasswordController: {}", ex.getMessage());
        return ErrorHandler.toOAuth2ErrorResponse(ex);
    }

    private void validateNoLoginRequestConstraints(NonLoggedInUserUpdatePasswordRequest request) {
        if (request.getUserName() != null && request.getUserName().length() > 64) {
            throw new OAuth2Exception("userName cannot exceed 64 characters");
        }
        if (request.getTenantId() != null) {
            if (request.getTenantId().length() > 256) {
                throw new OAuth2Exception("tenantId cannot exceed 256 characters");
            }
            if (!TENANT_PATTERN.matcher(request.getTenantId()).matches()) {
                throw new OAuth2Exception("Invalid tenantId format");
            }
        }
    }

    private String buildMissingFieldsMessage(org.egov.user.domain.model.NonLoggedInUserUpdatePasswordRequest model) {
        if (model == null) {
            return "Invalid password update request";
        }
        List<String> missing = new ArrayList<>();
        if (model.isUsernameAbsent()) {
            missing.add("userName is mandatory");
        }
        if (model.isOtpReferenceAbsent()) {
            missing.add("otpReference is mandatory");
        }
        if (model.isNewPasswordAbsent()) {
            missing.add("newPassword is mandatory");
        }
        if (model.isTenantIdAbsent()) {
            missing.add("tenantId is mandatory");
        }
        if (model.getType() == null) {
            missing.add("type is mandatory");
        }
        return missing.isEmpty() ? "Invalid password update request" : String.join(", ", missing);
    }

    private String extractServiceCallMessage(String rawError) {
        String fallback = "OTP validation unsuccessful";
        if (StringUtils.isBlank(rawError)) {
            return fallback;
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(rawError);
            JsonNode errorNode = root.path("error");
            if (!errorNode.isMissingNode()) {
                JsonNode fields = errorNode.path("fields");
                if (fields.isArray() && fields.size() > 0) {
                    String fieldMsg = fields.get(0).path("message").asText(null);
                    if (StringUtils.isNotBlank(fieldMsg)) {
                        return fieldMsg;
                    }
                }
                String msg = errorNode.path("message").asText(null);
                if (StringUtils.isNotBlank(msg)) {
                    return msg;
                }
            }
            JsonNode errorsArray = root.path("Errors");
            if (errorsArray.isArray() && errorsArray.size() > 0) {
                String msg = errorsArray.get(0).path("message").asText(null);
                if (StringUtils.isNotBlank(msg)) {
                    return msg;
                }
            }
        } catch (Exception e) {
            log.debug("Unable to parse ServiceCallException error JSON: {}", e.getMessage());
        }
        return fallback;
    }

    private String extractCustomExceptionMessage(CustomException ex) {
        if (ex.getErrors() != null && !ex.getErrors().isEmpty()) {
            List<String> messages = new ArrayList<>();
            for (String value : ex.getErrors().values()) {
                if (StringUtils.isNotBlank(value)) {
                    messages.add(value);
                }
            }
            if (!messages.isEmpty()) {
                return String.join(" ", messages);
            }
        }
        return StringUtils.isNotBlank(ex.getMessage()) ? ex.getMessage() : "Password update failed";
    }

    private String buildUserLookupErrorMessage(String template, NonLoggedInUserUpdatePasswordRequest request) {
        return String.format(template,
                StringUtils.defaultString(request.getUserName()),
                StringUtils.defaultString(request.getTenantId()));
    }
}
