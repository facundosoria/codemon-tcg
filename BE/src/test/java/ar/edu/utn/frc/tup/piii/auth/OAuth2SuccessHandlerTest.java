package ar.edu.utn.frc.tup.piii.auth;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.handler.OAuth2SuccessHandler;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.CustomOAuth2User;
import ar.edu.utn.frc.tup.piii.auth.service.LoginEventService;
import ar.edu.utn.frc.tup.piii.auth.service.OAuthCodeService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OAuth2SuccessHandlerTest {

    @Test
    void redirect_carries_only_the_one_time_code() throws Exception {
        AuthService authService = mock(AuthService.class);
        OAuthCodeService codes = mock(OAuthCodeService.class);
        OAuth2SuccessHandler handler = new OAuth2SuccessHandler(authService, mock(LoginEventService.class), codes);
        ReflectionTestUtils.setField(handler, "frontendUrl", "http://front");

        User user = User.builder().username("ash").build();
        CustomOAuth2User principal = mock(CustomOAuth2User.class);
        when(principal.getUser()).thenReturn(user);
        when(principal.getProvider()).thenReturn("GOOGLE");
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(principal);
        AuthResponse tokens = new AuthResponse("secret-access", "secret-refresh", 900L);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("9.8.7.6");
        request.addHeader("X-Forwarded-For", "10.0.0.1");
        when(authService.issueTokensAndTrustIp(eq(user), eq("9.8.7.6"), any(), any())).thenReturn(tokens);
        when(codes.createCode(tokens)).thenReturn("one-time");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(response.getRedirectedUrl()).isEqualTo("http://front/auth/callback?code=one-time");
    }
}
