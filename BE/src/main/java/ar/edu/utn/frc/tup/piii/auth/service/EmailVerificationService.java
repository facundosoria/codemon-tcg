package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.entity.EmailVerification;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.EmailVerificationRepository;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.shared.exception.EmailCodeExpiredException;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    public static final int CODE_EXPIRY_MINUTES = 30;
    private static final int MAX_ATTEMPTS = 5;
    private static final int BLOCK_MINUTES = 15;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final EmailVerificationRepository emailVerificationRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    @Transactional
    public void initiateVerification(User user) {
        emailVerificationRepository.deleteByUserId(user.getId());

        String rawCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));

        EmailVerification ev = EmailVerification.builder()
                .user(user)
                .codeHash(passwordEncoder.encode(rawCode))
                .codeExpiresAt(LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES))
                .build();
        emailVerificationRepository.save(ev);

        emailService.sendVerificationCode(user.getEmail(), rawCode);
        log.info("Verification initiated for user id={}", user.getId());
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, TooManyVerificationAttemptsException.class})
    public User verifyCode(String email, String rawCode) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid verification request"));

        EmailVerification ev = emailVerificationRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BadCredentialsException("Invalid verification request"));

        if (ev.isBlocked()) {
            throw new TooManyVerificationAttemptsException(
                    "Account is temporarily blocked. Please try again later.");
        }

        if (ev.isExpired()) {
            throw new EmailCodeExpiredException("CODE_EXPIRED");
        }

        if (!passwordEncoder.matches(rawCode, ev.getCodeHash())) {
            ev.setAttemptsCount(ev.getAttemptsCount() + 1);
            if (ev.getAttemptsCount() >= MAX_ATTEMPTS) {
                ev.setBlockedUntil(LocalDateTime.now().plusMinutes(BLOCK_MINUTES));
                emailVerificationRepository.save(ev);
                throw new TooManyVerificationAttemptsException("TOO_MANY_ATTEMPTS");
            }
            emailVerificationRepository.save(ev);
            throw new BadCredentialsException("Invalid verification request");
        }

        user.setEmailVerified(true);
        userRepository.save(user);

        emailVerificationRepository.deleteByUserId(user.getId());
        log.info("Email verified for user id={}", user.getId());
        return user;
    }

    @Transactional
    public void resendCode(String email) {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null || user.isEmailVerified()) {
            return;
        }

        EmailVerification ev = emailVerificationRepository.findByUserId(user.getId())
                .orElse(null);
        if (ev == null) {
            return;
        }

        if (ev.getLastResendAt() != null &&
                ev.getLastResendAt().plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Please wait before requesting another code.");
        }

        String rawCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        ev.setCodeHash(passwordEncoder.encode(rawCode));
        ev.setCodeExpiresAt(LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES));
        ev.setAttemptsCount(0);
        ev.setBlockedUntil(null);
        ev.setLastResendAt(LocalDateTime.now());
        emailVerificationRepository.save(ev);

        emailService.sendVerificationCode(user.getEmail(), rawCode);
        log.info("Verification code resent for user id={}", user.getId());
    }
}
