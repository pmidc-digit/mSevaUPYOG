package org.egov.user.web.controller;

import org.egov.tracer.model.CustomException;
import org.egov.tracer.model.ServiceCallException;
import org.egov.user.domain.exception.DuplicateUserNameException;
import org.egov.user.domain.exception.InvalidNonLoggedInUserUpdatePasswordRequestException;
import org.egov.user.domain.exception.InvalidUpdatePasswordRequestException;
import org.egov.user.domain.exception.UserNotFoundException;
import org.egov.user.domain.model.NonLoggedInUserUpdatePasswordRequest;
import org.egov.user.domain.model.UserSearchCriteria;
import org.egov.user.domain.service.UserService;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.mockito.Matchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RunWith(MockitoJUnitRunner.class)
public class PasswordNoLoginControllerTest {

    @Mock
    private UserService userService;

    private MockMvc mockMvc;

    @Before
    public void setUp() {
        PasswordController passwordController = new PasswordController(userService);
        mockMvc = MockMvcBuilders.standaloneSetup(passwordController).build();
    }

    @Test
    public void test_nologin_update_missing_fields_returns_oauth2_error_format() throws Exception {
        NonLoggedInUserUpdatePasswordRequest domainReq = NonLoggedInUserUpdatePasswordRequest.builder()
                .userName("emp01")
                .tenantId("pb")
                .build();

        doThrow(new InvalidNonLoggedInUserUpdatePasswordRequestException(domainReq))
                .when(userService).updatePasswordForNonLoggedInUser(any(), any());

        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"tenantId\":\"pb\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("otpReference is mandatory, newPassword is mandatory, type is mandatory"));
    }

    @Test
    public void test_nologin_update_invalid_tenant_format_returns_oauth2_error_format() throws Exception {
        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"otpReference\":\"123456\",\"newPassword\":\"Pass@123\",\"tenantId\":\"pb123!\",\"type\":\"EMPLOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("Invalid tenantId format"));

        verify(userService, never()).updatePasswordForNonLoggedInUser(any(), any());
    }

    @Test
    public void test_nologin_update_user_not_found_returns_oauth2_error_format() throws Exception {
        doThrow(new UserNotFoundException(UserSearchCriteria.builder().userName("emp01").build()))
                .when(userService).updatePasswordForNonLoggedInUser(any(), any());

        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"otpReference\":\"123456\",\"newPassword\":\"Pass@123\",\"tenantId\":\"pb\",\"type\":\"EMPLOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("User 'emp01' not found in tenant 'pb'"));
    }

    @Test
    public void test_nologin_update_duplicate_user_returns_oauth2_error_format() throws Exception {
        doThrow(new DuplicateUserNameException(UserSearchCriteria.builder().userName("emp01").build()))
                .when(userService).updatePasswordForNonLoggedInUser(any(), any());

        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"otpReference\":\"123456\",\"newPassword\":\"Pass@123\",\"tenantId\":\"pb.testing\",\"type\":\"EMPLOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("Multiple users found for 'emp01' in tenant 'pb.testing'"));
    }

    @Test
    public void test_nologin_update_disabled_flow_returns_oauth2_error_format() throws Exception {
        doThrow(new InvalidUpdatePasswordRequestException())
                .when(userService).updatePasswordForNonLoggedInUser(any(), any());

        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"9876543210\",\"otpReference\":\"123456\",\"newPassword\":\"Pass@123\",\"tenantId\":\"pb\",\"type\":\"CITIZEN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("Password update is disabled for OTP-based login."));
    }

    @Test
    public void test_nologin_update_otp_service_error_returns_oauth2_error_format() throws Exception {
        String otpErrorJson = "{\"responseInfo\":null,\"error\":{\"code\":400,\"message\":\"OTP validation unsuccessful\",\"description\":null,\"fields\":[{\"code\":\"OTP.VALIDATION_UNSUCCESSFUL\",\"message\":\"OTP validation unsuccessful\",\"field\":\"otp.otp\"}]}}";
        doThrow(new ServiceCallException(otpErrorJson))
                .when(userService).updatePasswordForNonLoggedInUser(any(), any());

        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"otpReference\":\"000000\",\"newPassword\":\"Pass@123\",\"tenantId\":\"pb\",\"type\":\"EMPLOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("OTP validation unsuccessful"));
    }

    @Test
    public void test_nologin_update_invalid_password_policy_returns_oauth2_error_format() throws Exception {
        Map<String, String> errorMap = new LinkedHashMap<>();
        errorMap.put("INVALID_PWD_LENGTH", "Password must be of minimum: 8 and maximum: 15 characters.");
        doThrow(new CustomException(errorMap))
                .when(userService).updatePasswordForNonLoggedInUser(any(), any());

        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"otpReference\":\"123456\",\"newPassword\":\"123\",\"tenantId\":\"pb\",\"type\":\"EMPLOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"))
                .andExpect(jsonPath("$.error_description").value("Password must be of minimum: 8 and maximum: 15 characters."));
    }

    @Test
    public void test_nologin_update_success() throws Exception {
        mockMvc.perform(post("/password/nologin/_update")
                        .contentType(MediaType.APPLICATION_JSON_UTF8)
                        .content("{\"userName\":\"emp01\",\"otpReference\":\"123456\",\"newPassword\":\"Pass@123\",\"tenantId\":\"pb\",\"type\":\"EMPLOYEE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responseInfo.status").value("200"));
    }
}
