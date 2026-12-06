package ar.edu.utn.frc.tup.piii.auth.controller;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginResponse;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailVerificationService;
import ar.edu.utn.frc.tup.piii.auth.service.OAuthCodeService;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import ar.edu.utn.frc.tup.piii.shared.ratelimit.RateLimitService;
import ar.edu.utn.frc.tup.piii.shared.security.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.BeforeEach;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = AuthController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtAuthenticationFilter.class
        )
)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AuthService authService;

    @MockBean
    private EmailVerificationService emailVerificationService;

    @MockBean
    private PasswordResetService passwordResetService;

    @MockBean
    private RateLimitService rateLimitService;

    @MockBean
    private OAuthCodeService oAuthCodeService;

    private static final AuthResponse FAKE_AUTH =
            new AuthResponse("access.token", "refresh-uuid", 900L);

    @BeforeEach
    void allowRateLimit() {
        when(rateLimitService.isAllowed(anyString(), anyString(), anyInt(), anyInt())).thenReturn(true);
    }

    // --- POST /api/auth/oauth2/exchange ---

    @Test
    void oauthExchange_validCode_returnsTokens() throws Exception {
        when(oAuthCodeService.exchange("one-time")).thenReturn(FAKE_AUTH);

        mockMvc.perform(post("/api/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"one-time\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access.token"))
                .andExpect(jsonPath("$.refreshToken").value("refresh-uuid"));
    }

    @Test
    void oauthExchange_invalidCode_returns401() throws Exception {
        when(oAuthCodeService.exchange("used"))
                .thenThrow(new org.springframework.security.authentication.BadCredentialsException("Invalid or expired code"));

        mockMvc.perform(post("/api/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"used\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void oauthExchange_blankCode_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- POST /api/auth/register ---

    @Test
    void register_success_returns201() throws Exception {
        // Given
        when(authService.register(any(), any(), any(), any())).thenReturn(FAKE_AUTH);

        // When / Then
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "ash",
                                "email", "ash@test.com",
                                "password", "Test1234!",
                                "confirmPassword", "Test1234!"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").value("access.token"))
                .andExpect(jsonPath("$.refreshToken").value("refresh-uuid"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.message").value("User registered successfully"));
    }

    // --- POST /api/auth/login ---

    @Test
    void login_success_returns200() throws Exception {
        // Given
        LoginResponse loginResponse = LoginResponse.tokens(FAKE_AUTH);
        when(authService.login(any(), any(), any(), any())).thenReturn(loginResponse);

        // When / Then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "usernameOrEmail", "ash@test.com",
                                "password", "Test1234!",
                                "rememberMe", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access.token"))
                .andExpect(jsonPath("$.requires2FA").value(false));
    }

    @Test
    void login_requires2FA_returnsChallenge() throws Exception {
        // Given
        LoginResponse challengeResponse = LoginResponse.challenge("challenge-token");
        when(authService.login(any(), any(), any(), any())).thenReturn(challengeResponse);

        // When / Then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "usernameOrEmail", "ash@test.com",
                                "password", "Test1234!",
                                "rememberMe", false
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requires2FA").value(true))
                .andExpect(jsonPath("$.verificationToken").value("challenge-token"));
    }

    // --- POST /api/auth/2fa/verify ---

    @Test
    void verify2FA_success_returns200() throws Exception {
        // Given
        when(authService.verify2FA(eq("token-123"), eq("123456"), any(), any(), any()))
                .thenReturn(FAKE_AUTH);

        // When / Then
        mockMvc.perform(post("/api/auth/2fa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "verificationToken", "token-123",
                                "code", "123456"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access.token"));
    }

    // --- POST /api/auth/refresh ---

    @Test
    void refresh_success_returns200() throws Exception {
        // Given
        when(authService.refresh("refresh-uuid")).thenReturn(FAKE_AUTH);

        // When / Then
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "refreshToken", "refresh-uuid"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access.token"));
    }

    // --- POST /api/auth/logout ---

    @Test
    void logout_success_returns200() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer some.jwt.token")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "refreshToken", "refresh-uuid"
                        ))))
                .andExpect(status().isOk());

        verify(authService).logout("refresh-uuid", "some.jwt.token");
    }

    @Test
    void logout_noAuthorizationHeader_passesNullAccessToken() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "refreshToken", "refresh-uuid"
                        ))))
                .andExpect(status().isOk());

        verify(authService).logout("refresh-uuid", null);
    }

    // --- POST /api/auth/verify-email ---

    @Test
    void verifyEmail_success_returnsTokens() throws Exception {
        // Given
        User user = User.builder().id(1L).username("ash").email("ash@test.com")
                .passwordHash("hashed").emailVerified(true).build();
        when(emailVerificationService.verifyCode("ash@test.com", "123456")).thenReturn(user);
        when(authService.issueTokensAndTrustIp(eq(user), any(), any(), any()))
                .thenReturn(FAKE_AUTH);

        // When / Then
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "ash@test.com",
                                "code", "123456"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access.token"));
    }

    // --- POST /api/auth/resend-code ---

    @Test
    void resendCode_success_returns200() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/auth/resend-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "ash@test.com"
                        ))))
                .andExpect(status().isOk());

        verify(emailVerificationService).resendCode("ash@test.com");
    }

    // --- POST /api/auth/forgot-password ---

    @Test
    void forgotPassword_success_returns200() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "ash@test.com"
                        ))))
                .andExpect(status().isOk());

        verify(passwordResetService).initiateReset("ash@test.com");
    }

    // --- POST /api/auth/verify-reset-code ---

    @Test
    void verifyResetCode_success_returns200() throws Exception {
        // When / Then
        mockMvc.perform(post("/api/auth/verify-reset-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "ash@test.com",
                                "code", "654321"
                        ))))
                .andExpect(status().isOk());

        verify(passwordResetService).verifyCode("ash@test.com", "654321");
    }

    // --- POST /api/auth/reset-password ---

    @Test
    void resetPassword_success_returns200() throws Exception {
        // Given
        User user = User.builder().id(1L).username("ash").email("ash@test.com")
                .passwordHash("hashed").emailVerified(true).build();
        when(passwordResetService.resetPassword("ash@test.com", "654321", "NewPass123!"))
                .thenReturn(user);

        // When / Then
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "ash@test.com",
                                "code", "654321",
                                "newPassword", "NewPass123!"
                        ))))
                .andExpect(status().isOk());

        verify(authService).trustClientIp(eq(user), anyString());
    }
}
