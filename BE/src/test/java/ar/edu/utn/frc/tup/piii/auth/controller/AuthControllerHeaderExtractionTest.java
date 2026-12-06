package ar.edu.utn.frc.tup.piii.auth.controller;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginResponse;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailVerificationService;
import ar.edu.utn.frc.tup.piii.auth.service.OAuthCodeService;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import ar.edu.utn.frc.tup.piii.shared.ratelimit.RateLimitService;
import ar.edu.utn.frc.tup.piii.shared.security.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = AuthController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtAuthenticationFilter.class
        )
)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerHeaderExtractionTest {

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

    private static final String LOGIN_BODY = """
            {"usernameOrEmail":"ash@test.com","password":"Test1234!","rememberMe":false}
            """;

    private static final LoginResponse TOKENS =
            LoginResponse.tokens(new AuthResponse("access.token", "refresh-uuid", 900L));

    @BeforeEach
    void allowRateLimit() {
        when(rateLimitService.isAllowed(anyString(), anyString(), anyInt(), anyInt())).thenReturn(true);
        when(authService.login(any(), any(), any(), any())).thenReturn(TOKENS);
    }

    // ---- IP del cliente: los encabezados enviados por el cliente se ignoran ----

    @ParameterizedTest
    @ValueSource(strings = {"203.0.113.1", "203.0.113.1, 10.0.0.1, 172.16.0.1", "   "})
    void login_xForwardedFor_isIgnored(String header) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Forwarded-For", header)
                        .header("X-Real-IP", "203.0.113.9")
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        // MockMvc setea remoteAddr a "127.0.0.1" por defecto
        verify(authService).login(any(), eq("127.0.0.1"), any(), any());
    }

    // ---- extractUserAgent: User-Agent corto → pasa sin cambios ----

    @Test
    void login_shortUserAgent_passedThrough() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("User-Agent", "Mozilla/5.0")
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        verify(authService).login(any(), any(), eq("Mozilla/5.0"), any());
    }

    // ---- extractUserAgent: User-Agent > 500 chars → truncado a 500 ----

    @Test
    void login_longUserAgent_truncatedTo500() throws Exception {
        String longUa = "A".repeat(600);
        String expected = longUa.substring(0, 500);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("User-Agent", longUa)
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        verify(authService).login(any(), any(), eq(expected), any());
    }

    // ---- extractUserAgent: sin cabecera → null ----

    @Test
    void login_noUserAgent_passesNull() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        verify(authService).login(any(), any(), isNull(), any());
    }

    // ---- extractAcceptLanguage: Accept-Language corto → pasa sin cambios ----

    @Test
    void login_shortAcceptLanguage_passedThrough() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "es-AR,es;q=0.9")
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        verify(authService).login(any(), any(), any(), eq("es-AR,es;q=0.9"));
    }

    // ---- extractAcceptLanguage: Accept-Language > 100 chars → truncado a 100 ----

    @Test
    void login_longAcceptLanguage_truncatedTo100() throws Exception {
        String longLang = "es-AR,es;q=0.9,en;q=0.8,".repeat(10); // bien más de 100 chars
        String expected = longLang.substring(0, 100);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", longLang)
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        verify(authService).login(any(), any(), any(), eq(expected));
    }

    // ---- extractAcceptLanguage: sin cabecera → null ----

    @Test
    void login_noAcceptLanguage_passesNull() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_BODY))
                .andExpect(status().isOk());

        verify(authService).login(any(), any(), any(), isNull());
    }

    // ---- logout: header Authorization presente pero sin "Bearer " → accessToken=null ----

    @Test
    void logout_nonBearerAuthHeader_passesNullAccessToken() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Basic dXNlcjpwYXNz")
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", "refresh-uuid"))))
                .andExpect(status().isOk());

        verify(authService).logout("refresh-uuid", null);
    }
}
