package ar.edu.utn.frc.tup.piii.auth.handler;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.CustomOAuth2User;
import ar.edu.utn.frc.tup.piii.auth.service.LoginEventService;
import ar.edu.utn.frc.tup.piii.auth.service.OAuthCodeService;
import ar.edu.utn.frc.tup.piii.shared.net.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final AuthService authService;
    private final LoginEventService loginEventService;
    private final OAuthCodeService oAuthCodeService;

    @Value("${codemon.frontend-url}")
    private String frontendUrl;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        CustomOAuth2User principal = (CustomOAuth2User) authentication.getPrincipal();
        String clientIp      = ClientIp.from(request);
        String userAgent     = extractUserAgent(request);
        String acceptLanguage = extractAcceptLanguage(request);
        String provider      = principal.getProvider();

        AuthResponse tokens = authService.issueTokensAndTrustIp(principal.getUser(), clientIp, userAgent, acceptLanguage);
        loginEventService.record(principal.getUser(), clientIp, provider, userAgent, acceptLanguage);

        String redirectUrl = UriComponentsBuilder
                .fromUriString(frontendUrl + "/auth/callback")
                .queryParam("code", oAuthCodeService.createCode(tokens))
                .build().toUriString();

        log.info("OAuth2 login success for user id={} provider={}, redirecting to callback",
                principal.getUser().getId(), provider);
        response.sendRedirect(redirectUrl);
    }

    private String extractUserAgent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua != null && ua.length() > 500) {
            return ua.substring(0, 500);
        }
        return ua;
    }

    private String extractAcceptLanguage(HttpServletRequest request) {
        String lang = request.getHeader("Accept-Language");
        if (lang != null && lang.length() > 100) {
            return lang.substring(0, 100);
        }
        return lang;
    }
}
