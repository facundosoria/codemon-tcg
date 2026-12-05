package ar.edu.utn.frc.tup.piii.auth.controller;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.ForgotPasswordRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.VerifyResetCodeRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.LoginResponse;
import ar.edu.utn.frc.tup.piii.auth.dto.OAuthExchangeRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.RefreshTokenRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.RegisterRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.ResendCodeRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.ResetPasswordRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.TwoFactorVerifyRequest;
import ar.edu.utn.frc.tup.piii.auth.dto.VerifyEmailRequest;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.service.AuthService;
import ar.edu.utn.frc.tup.piii.auth.service.EmailVerificationService;
import ar.edu.utn.frc.tup.piii.auth.service.OAuthCodeService;
import ar.edu.utn.frc.tup.piii.auth.service.PasswordResetService;
import ar.edu.utn.frc.tup.piii.shared.net.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordResetService passwordResetService;
    private final OAuthCodeService oAuthCodeService;

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request,
                                                        HttpServletRequest httpRequest) {
        AuthResponse response = authService.register(request, ClientIp.from(httpRequest), extractUserAgent(httpRequest), extractAcceptLanguage(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "message", "User registered successfully",
                "accessToken", response.accessToken(),
                "refreshToken", response.refreshToken(),
                "expiresIn", response.expiresIn()
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.login(request,
                ClientIp.from(httpRequest), extractUserAgent(httpRequest), extractAcceptLanguage(httpRequest)));
    }

    @PostMapping("/2fa/verify")
    public ResponseEntity<AuthResponse> verify2FA(@Valid @RequestBody TwoFactorVerifyRequest request,
                                                  HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.verify2FA(
                request.verificationToken(), request.code(),
                ClientIp.from(httpRequest), extractUserAgent(httpRequest), extractAcceptLanguage(httpRequest)));
    }

    @PostMapping("/oauth2/exchange")
    public ResponseEntity<AuthResponse> exchangeOAuthCode(@Valid @RequestBody OAuthExchangeRequest request) {
        return ResponseEntity.ok(oAuthCodeService.exchange(request.code()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request,
                                       HttpServletRequest httpRequest) {
        String header = httpRequest.getHeader("Authorization");
        String accessToken = (header != null && header.startsWith("Bearer ")) ? header.substring(7) : null;
        authService.logout(request.refreshToken(), accessToken);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/verify-email")
    public ResponseEntity<AuthResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                                                    HttpServletRequest httpRequest) {
        User verifiedUser = emailVerificationService.verifyCode(request.email(), request.code());
        return ResponseEntity.ok(authService.issueTokensAndTrustIp(
                verifiedUser, ClientIp.from(httpRequest), extractUserAgent(httpRequest), extractAcceptLanguage(httpRequest)));
    }

    @PostMapping("/resend-code")
    public ResponseEntity<Void> resendCode(@Valid @RequestBody ResendCodeRequest request) {
        emailVerificationService.resendCode(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/verify-reset-code")
    public ResponseEntity<Void> verifyResetCode(@Valid @RequestBody VerifyResetCodeRequest request) {
        passwordResetService.verifyCode(request.email(), request.code());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.initiateReset(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                              HttpServletRequest httpRequest) {
        User user = passwordResetService.resetPassword(request.email(), request.code(), request.newPassword());
        authService.trustClientIp(user, ClientIp.from(httpRequest));
        return ResponseEntity.ok().build();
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
