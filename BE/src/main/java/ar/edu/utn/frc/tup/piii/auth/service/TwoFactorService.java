package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.entity.TwoFactorChallenge;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.TwoFactorChallengeRepository;
import ar.edu.utn.frc.tup.piii.shared.exception.EmailCodeExpiredException;
import ar.edu.utn.frc.tup.piii.shared.exception.TooManyVerificationAttemptsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    public static final int CODE_EXPIRY_MINUTES = 5;
    private static final int MAX_ATTEMPTS = 5;
    private static final int BLOCK_MINUTES = 15;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final TwoFactorChallengeRepository challengeRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    @Transactional
    public String initiateChallenge(User user) {
        challengeRepository.deleteByUserId(user.getId());

        String rawCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        String rawToken = UUID.randomUUID().toString();

        TwoFactorChallenge challenge = TwoFactorChallenge.builder()
                .user(user)
                .tokenHash(hashToken(rawToken))
                .codeHash(passwordEncoder.encode(rawCode))
                .expiresAt(LocalDateTime.now().plusMinutes(CODE_EXPIRY_MINUTES))
                .build();
        challengeRepository.save(challenge);

        emailService.send2FACode(user.getEmail(), rawCode);
        log.info("2FA challenge initiated for user id={}", user.getId());
        return rawToken;
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, TooManyVerificationAttemptsException.class})
    public User verifyChallenge(String rawToken, String rawCode) {
        TwoFactorChallenge challenge = challengeRepository
                .findByTokenHash(hashToken(rawToken))
                .orElseThrow(() -> new BadCredentialsException("Invalid or expired 2FA token"));

        if (challenge.isBlocked()) {
            throw new TooManyVerificationAttemptsException(
                    "2FA is temporarily blocked. Please try again later.");
        }
        if (challenge.isExpired()) {
            throw new EmailCodeExpiredException("2FA_CODE_EXPIRED");
        }
        if (!passwordEncoder.matches(rawCode, challenge.getCodeHash())) {
            challenge.setAttemptsCount(challenge.getAttemptsCount() + 1);
            if (challenge.getAttemptsCount() >= MAX_ATTEMPTS) {
                challenge.setBlockedUntil(LocalDateTime.now().plusMinutes(BLOCK_MINUTES));
                challengeRepository.save(challenge);
                throw new TooManyVerificationAttemptsException("TOO_MANY_2FA_ATTEMPTS");
            }
            challengeRepository.save(challenge);
            throw new BadCredentialsException("Invalid 2FA code");
        }

        User user = challenge.getUser();
        challengeRepository.deleteByUserId(user.getId());
        log.info("2FA verified for user id={}", user.getId());
        return user;
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
