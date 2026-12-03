package org.egov.user.domain.service;

import org.egov.common.contract.request.RequestInfo;
import org.egov.user.domain.model.Role;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.UserSearchCriteria;
import org.egov.user.domain.model.enums.UserType;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.egov.user.persistence.repository.FileStoreRepository;
import org.egov.user.persistence.repository.OtpRepository;
import org.egov.user.persistence.repository.UserRepository;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.common.exceptions.OAuth2Exception;
import org.springframework.security.oauth2.provider.token.TokenStore;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.Assert.*;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.*;

@RunWith(MockitoJUnitRunner.class)
public class EmployeeLoginServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private OtpRepository otpRepository;
    @Mock
    private FileStoreRepository fileRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private EncryptionDecryptionUtil encryptionDecryptionUtil;
    @Mock
    private TokenStore tokenStore;

    private UserService userService;

    @Before
    public void setUp() {
        userService = new UserService(userRepository, otpRepository, fileRepository, passwordEncoder,
                encryptionDecryptionUtil, tokenStore, 90, false, false,
                "((?=.*\\d)(?=.*[a-z])(?=.*[A-Z])(?=.*[@#$%])(?=\\S+$))", 15, 8);
        ReflectionTestUtils.setField(userService, "maxInvalidLoginAttempts", 7L);
        ReflectionTestUtils.setField(userService, "maxInvalidLoginAttemptsPeriod", 60L);
        ReflectionTestUtils.setField(userService, "accountUnlockCoolDownPeriod", 60L);

        when(encryptionDecryptionUtil.encryptObject(any(UserSearchCriteria.class), eq("UserSearchCriteria"), eq(UserSearchCriteria.class)))
                .thenAnswer(inv -> inv.getArguments()[0]);
    }

    @Test
    public void test_authenticate_employee_user_not_found_throws_oauth2_exception() {
        when(userRepository.findAll(any(UserSearchCriteria.class))).thenReturn(Collections.emptyList());

        try {
            userService.authenticateEmployee("emp01", "Pass@123", "pb", new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("invalid_request", e.getOAuth2ErrorCode());
            assertEquals("Invalid username or password", e.getMessage());
        }
    }

    @Test
    public void test_authenticate_employee_wrong_password_returns_attempts_left() {
        User employee = User.builder()
                .uuid("emp-uuid-1")
                .userName("emp01")
                .password("$2a$10$hashed")
                .type(UserType.EMPLOYEE)
                .tenantId("pb")
                .active(true)
                .accountLocked(false)
                .roles(Collections.singleton(Role.builder().code("EMPLOYEE").build()))
                .build();

        when(userRepository.findAll(any(UserSearchCriteria.class))).thenReturn(Collections.singletonList(employee));
        when(passwordEncoder.matches("wrongpass", "$2a$10$hashed")).thenReturn(false);
        when(userRepository.fetchFailedAttemptsByUserAndTime(eq("emp-uuid-1"), anyLong()))
                .thenReturn(Collections.emptyList());

        try {
            userService.authenticateEmployee("emp01", "wrongpass", "pb", new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("invalid_request", e.getOAuth2ErrorCode());
            assertEquals("Invalid username or password. You have 6 attempt(s) remaining.", e.getMessage());
            assertEquals("PASSWORD", e.getAdditionalInformation().get("auth_type"));
            assertEquals("6", e.getAdditionalInformation().get("attempts_left"));
            assertEquals("7", e.getAdditionalInformation().get("max_attempts"));
        }
    }

    @Test
    public void test_authenticate_employee_inactive_user_throws_oauth2_exception() {
        User inactiveEmployee = User.builder()
                .uuid("emp-uuid-1")
                .userName("emp01")
                .type(UserType.EMPLOYEE)
                .tenantId("pb")
                .active(false)
                .roles(Collections.singleton(Role.builder().code("EMPLOYEE").build()))
                .build();

        when(userRepository.findAll(any(UserSearchCriteria.class))).thenReturn(Collections.singletonList(inactiveEmployee));

        try {
            userService.authenticateEmployee("emp01", "Pass@123", "pb", new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("invalid_request", e.getOAuth2ErrorCode());
            assertEquals("Your account is deactivated. Please contact support.", e.getMessage());
        }
    }

    @Test
    public void test_authenticate_employee_locked_user_throws_account_locked_exception() {
        User lockedEmployee = User.builder()
                .uuid("emp-uuid-1")
                .userName("emp01")
                .type(UserType.EMPLOYEE)
                .tenantId("pb")
                .active(true)
                .accountLocked(true)
                .accountLockedDate(System.currentTimeMillis() - 60_000L)
                .roles(Collections.singleton(Role.builder().code("EMPLOYEE").build()))
                .build();

        when(userRepository.findAll(any(UserSearchCriteria.class))).thenReturn(Collections.singletonList(lockedEmployee));

        try {
            userService.authenticateEmployee("emp01", "Pass@123", "pb", new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("invalid_request", e.getOAuth2ErrorCode());
            assertEquals("true", e.getAdditionalInformation().get("account_locked"));
            assertTrue(e.getMessage().contains("Account is locked"));
        }
    }

    @Test
    public void test_authenticate_employee_blank_fields_throw_oauth2_exception() {
        try {
            userService.authenticateEmployee(" ", "Pass@123", "pb", new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("UserName is mandatory", e.getMessage());
        }

        try {
            userService.authenticateEmployee("emp01", "", "pb", new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("Password is mandatory", e.getMessage());
        }

        try {
            userService.authenticateEmployee("emp01", "Pass@123", null, new RequestInfo());
            fail("Expected OAuth2Exception");
        } catch (OAuth2Exception e) {
            assertEquals("TenantId is mandatory", e.getMessage());
        }
    }

    @Test
    public void test_authenticate_employee_success_resets_attempts_and_returns_decrypted_user() {
        User employee = User.builder()
                .uuid("emp-uuid-1")
                .userName("emp01")
                .password("$2a$10$hashed")
                .type(UserType.EMPLOYEE)
                .tenantId("pb")
                .active(true)
                .accountLocked(false)
                .roles(Collections.singleton(Role.builder().code("EMPLOYEE").build()))
                .build();

        when(userRepository.findAll(any(UserSearchCriteria.class))).thenReturn(Collections.singletonList(employee));
        when(passwordEncoder.matches("Pass@123", "$2a$10$hashed")).thenReturn(true);
        when(encryptionDecryptionUtil.decryptObject(eq(employee), eq("User"), eq(User.class), any()))
                .thenReturn(employee);

        User result = userService.authenticateEmployee("emp01", "Pass@123", "pb", new RequestInfo());
        assertNotNull(result);
        assertEquals("emp01", result.getUserName());
        verify(userRepository, times(1)).resetFailedLoginAttemptsForUser("emp-uuid-1");
    }
}
