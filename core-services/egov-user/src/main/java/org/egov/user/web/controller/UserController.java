package org.egov.user.web.controller;

import static org.egov.tracer.http.HttpUtils.isInterServiceCall;
import static org.springframework.util.CollectionUtils.isEmpty;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import javax.validation.Valid;

import org.egov.common.contract.response.ResponseInfo;
import org.egov.tracer.model.CustomException;
import org.egov.user.domain.model.UpdateRequest;
import org.egov.user.domain.model.UpdateResponse;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.UserDetail;
import org.egov.user.domain.model.UserSearchCriteria;
import org.egov.user.domain.service.CitizenLoginService;
import org.egov.user.domain.service.TokenService;
import org.egov.user.domain.service.UserService;
import org.egov.user.web.contract.CitizenLoginRequest;
import org.egov.user.web.contract.CitizenLoginResponse;
import org.egov.user.web.contract.CreateUserRequest;
import org.egov.user.web.contract.UserDetailResponse;
import org.egov.user.web.contract.UserRequest;
import org.egov.user.web.contract.UserSearchRequest;
import org.egov.user.web.contract.UserSearchResponse;
import org.egov.user.web.contract.UserSearchResponseContent;
import org.egov.user.web.contract.EmployeeLoginRequest;
import org.egov.user.web.contract.UserUnlockRequest;
import org.egov.user.web.contract.auth.CustomUserDetails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.common.exceptions.OAuth2Exception;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

@RestController
@Slf4j
public class UserController {

    private UserService userService;
    private TokenService tokenService;

    @Autowired(required = false)
    private CitizenLoginService citizenLoginService;

    @Value("${mobile.number.validation.workaround.enabled}")
    private String mobileValidationWorkaroundEnabled;

    @Value("${otp.validation.register.mandatory}")
    private boolean IsValidationMandatory;

    @Value("${citizen.registration.withlogin.enabled}")
    private boolean isRegWithLoginEnabled;

    @Value("${egov.user.search.default.size:50}")
    private Integer defaultSearchSize;

    @Value("${egov.user.internal.search.default.size:500}")
    private Integer defaultInternalSearchSize;

    @Autowired
    public UserController(UserService userService, TokenService tokenService) {
        this.userService = userService;
        this.tokenService = tokenService;
    }

    /**
     * end-point to create the citizen with otp.Here otp is mandatory to create
     * citizen.
     *
     * @param createUserRequest
     * @return
     */
    @PostMapping("/citizen/_create")
    public Object createCitizen(@RequestBody @Valid CreateUserRequest createUserRequest) {
        log.info("Received Citizen Registration Request  " + createUserRequest);
        User user = createUserRequest.toDomain(true);
        user.setOtpValidationMandatory(IsValidationMandatory);
        if (isRegWithLoginEnabled) {
            Object object = userService.registerWithLogin(user, createUserRequest.getRequestInfo());
            return new ResponseEntity<>(object, HttpStatus.OK);
        }
        User createdUser = userService.createCitizen(user, createUserRequest.getRequestInfo());
        return createResponse(createdUser);
    }

    /**
     * Endpoint for citizen login with multi-profile support.
     * Step 1: Validates mobile + OTP, returns direct token if 1 user exists or profile list with verificationToken if >1 users exist.
     * Step 2: Validates verificationToken + userUuid and returns the token for the selected user.
     *
     * @param loginRequest
     * @return CitizenLoginResponse
     */
    @PostMapping({"/citizen/_login", "/users/citizen/_login"})
    public ResponseEntity<CitizenLoginResponse> citizenLogin(@RequestBody CitizenLoginRequest loginRequest) {
        log.info("Received citizen login request");
        if (loginRequest == null) {
            throw new OAuth2Exception("Request body cannot be null");
        }
        if (citizenLoginService == null) {
            log.error("CitizenLoginService is not initialized");
            throw new OAuth2Exception("Citizen login service is currently unavailable");
        }
        try {
            CitizenLoginResponse response = citizenLoginService.login(loginRequest);
            return new ResponseEntity<>(response, HttpStatus.OK);
        } catch (OAuth2Exception ex) {
            throw ex;
        } catch (CustomException ex) {
            throw new OAuth2Exception(ex.getMessage(), ex);
        }
    }

    @ExceptionHandler(OAuth2Exception.class)
    public ResponseEntity<Map<String, Object>> handleOAuth2Exception(OAuth2Exception ex) {
        log.warn("OAuth2Exception in UserController: {}", ex.getMessage());
        Map<String, Object> errorMap = new LinkedHashMap<>();
        errorMap.put("error", ex.getOAuth2ErrorCode());
        errorMap.put("error_description", ex.getMessage());
        if (ex.getAdditionalInformation() != null) {
            errorMap.putAll(ex.getAdditionalInformation());
        }
        return new ResponseEntity<>(errorMap, HttpStatus.BAD_REQUEST);
    }

    /**
     * end-point to create the user without otp validation.
     *
     * @param createUserRequest
     * @param headers
     * @return
     */
    @PostMapping("/users/_createnovalidate")
    public UserDetailResponse createUserWithoutValidation(@RequestBody @Valid CreateUserRequest createUserRequest,
            @RequestHeader HttpHeaders headers) {

        User user = createUserRequest.toDomain(true);
        user.setMobileValidationMandatory(isMobileValidationRequired(headers));
        user.setOtpValidationMandatory(false);
        final User newUser = userService.createUser(user, createUserRequest.getRequestInfo());
        return createResponse(newUser);
    }

    /**
     * end-point to search the users by providing userSearchRequest. In Request
     * if there is no active filed value, it will fetch only active users
     *
     * @param request
     * @return
     */
    @PostMapping("/_search")
    public UserSearchResponse get(@RequestBody @Valid UserSearchRequest request, @RequestHeader HttpHeaders headers) {

        log.info("Received User search Request  " + request);
        if (request.getActive() == null) {
            request.setActive(true);
        }
        return searchUsers(request, headers);
    }

    @PostMapping("/_searchV2")
    public UserSearchResponse getV2(@RequestBody @Valid UserSearchRequest request, @RequestHeader HttpHeaders headers) {

        log.info("Received User search Request  " + request);
        // Force active = null to disable filtering
        request.setActive(null);
        log.info("Received User search Request  " + request);
        return searchUsers(request, headers);
    }

    /**
     * end-point to search the users by providing userSearchRequest. In Request
     * if there is no active filed value, it will fetch all(active & inactive)
     * users.
     *
     * @param request
     * @return
     */
    @PostMapping("/v1/_search")
    public UserSearchResponse getV1(@RequestBody UserSearchRequest request, @RequestHeader HttpHeaders headers) {
        return searchUsers(request, headers);
    }

    /**
     * end-point to fetch the user details by access-token
     *
     * @param accessToken
     * @return
     */
    @PostMapping("/_details")
    public CustomUserDetails getUser(@RequestParam(value = "access_token") String accessToken) {
        final UserDetail userDetail = tokenService.getUser(accessToken);
        return new CustomUserDetails(userDetail);
        // no encrypt/decrypt
    }

    /**
     * end-point to update the user details without otp validations.
     *
     * @param createUserRequest
     * @param headers
     * @return
     */
    @PostMapping("/users/_updatenovalidate")
    public UpdateResponse updateUserWithoutValidation(@RequestBody final @Valid CreateUserRequest createUserRequest,
            @RequestHeader HttpHeaders headers) {
        User user = createUserRequest.toDomain(false);
        user.setMobileValidationMandatory(isMobileValidationRequired(headers));
        final User updatedUser = userService.updateWithoutOtpValidation(user, createUserRequest.getRequestInfo());
        return createResponseforUpdate(updatedUser);
    }

    /**
     * end-point to update user profile.
     *
     * @param createUserRequest
     * @return
     */
    @PostMapping("/profile/_update")
    public UpdateResponse patch(@RequestBody final @Valid CreateUserRequest createUserRequest) {
        log.info("Received Profile Update Request  " + createUserRequest);
        User user = createUserRequest.toDomain(false);
        final User updatedUser = userService.partialUpdate(user, createUserRequest.getRequestInfo());
        return createResponseforUpdate(updatedUser);
    }

    /**
     * Authenticates an employee without generating a token.
     * returns user object on success.
     *
     * @param loginRequest
     * @return
     */
    @PostMapping("/employee/_login")
    public UserDetailResponse employeeLogin(@RequestBody EmployeeLoginRequest loginRequest) {
        if (loginRequest == null) {
            throw new OAuth2Exception("Request body cannot be null");
        }
        log.info("Received Employee Login Request for: {}", loginRequest.getUserName());
        try {
            User authenticatedUser = userService.authenticateEmployee(
                    loginRequest.getUserName(),
                    loginRequest.getPassword(),
                    loginRequest.getTenantId(),
                    loginRequest.getRequestInfo());
            return createResponse(authenticatedUser);
        } catch (OAuth2Exception ex) {
            throw ex;
        } catch (CustomException ex) {
            throw new OAuth2Exception(ex.getMessage(), ex);
        }
    }

    /**
     * Endpoint to unlock a locked/blocked user account and clear failed login attempts.
     *
     * @param unlockRequest
     * @return UserDetailResponse containing the unlocked user details
     */
    @PostMapping({"/users/_unlock", "/_unlock"})
    public UserDetailResponse unlockUser(@RequestBody @Valid UserUnlockRequest unlockRequest) {
        log.info("Received User Unlock Request for user: {}, uuid: {}",
                unlockRequest != null ? unlockRequest.getUserName() : null,
                unlockRequest != null ? unlockRequest.getUuid() : null);
        User unlockedUser = userService.unlockUser(unlockRequest);
        return createResponse(unlockedUser);
    }

    private UserDetailResponse createResponse(User newUser) {
        UserRequest userRequest = new UserRequest(newUser);
        ResponseInfo responseInfo = ResponseInfo.builder().status(String.valueOf(HttpStatus.OK.value())).build();
        return new UserDetailResponse(responseInfo, Collections.singletonList(userRequest));
    }

    private UpdateResponse createResponseforUpdate(User newUser) {
        UpdateRequest updateRequest = new UpdateRequest(newUser);
        ResponseInfo responseInfo = ResponseInfo.builder().status(String.valueOf(HttpStatus.OK.value())).build();
        return new UpdateResponse(responseInfo, Collections.singletonList(updateRequest));
    }

    private UserSearchResponse searchUsers(@RequestBody UserSearchRequest request, HttpHeaders headers) {

        UserSearchCriteria searchCriteria = request.toDomain();

        if (!isInterServiceCall(headers)) {
            if ((isEmpty(searchCriteria.getId()) && isEmpty(searchCriteria.getUuid()))
                    && (searchCriteria.getLimit() > defaultSearchSize
                            || searchCriteria.getLimit() == 0))
                searchCriteria.setLimit(defaultSearchSize);
        } else if ((searchCriteria.getLimit() > defaultInternalSearchSize || searchCriteria.getLimit() == 0))
            searchCriteria.setLimit(defaultInternalSearchSize);

        List<User> userModels = userService.searchUsers(searchCriteria, isInterServiceCall(headers),
                request.getRequestInfo());
        List<UserSearchResponseContent> userContracts = userModels.stream().map(UserSearchResponseContent::new)
                .collect(Collectors.toList());
        ResponseInfo responseInfo = ResponseInfo.builder().status(String.valueOf(HttpStatus.OK.value())).build();
        return new UserSearchResponse(responseInfo, userContracts);
    }

    private boolean isMobileValidationRequired(HttpHeaders headers) {
        boolean x_pass_through_gateway = !isInterServiceCall(headers);
        if (mobileValidationWorkaroundEnabled != null && Boolean.valueOf(mobileValidationWorkaroundEnabled)
                && !x_pass_through_gateway) {
            return false;
        }
        return true;
    }

}
