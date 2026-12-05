package ar.edu.utn.frc.tup.piii.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String fromAddress;

    // Solo true en el modo demo (docker-compose.demo.yml). Default false (seguro).
    @Value("${codemon.mail.log-codes-without-smtp:false}")
    private boolean logCodesWithoutSmtp;

    @Async
    public void send2FACode(String toEmail, String code) {
        if (loggedInsteadOfSent("2FA", toEmail, code)) {
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Your Codemon login code");
            message.setText(
                    "Codemon TCG — Two-Factor Authentication\n\n" +
                    "Your login code is: " + code + "\n\n" +
                    "This code expires in 5 minutes and can only be used once.\n" +
                    "If you did not attempt to log in, please change your password immediately."
            );
            mailSender.send(message);
            log.info("2FA email sent to {}", toEmail);
        } catch (MailException e) {
            log.error("Failed to send 2FA email to {}: {}", toEmail, e.getMessage());
        }
    }

    @Async
    public void sendPasswordResetCode(String toEmail, String username, String code) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Codemon — Password Reset Code");
            message.setText(
                    "Hi " + username + ",\n\n" +
                    "Your password reset code is: " + code + "\n\n" +
                    "This code expires in 30 minutes.\n" +
                    "If you did not request this, please ignore this email."
            );
            mailSender.send(message);
            log.info("Password reset email sent to {}", toEmail);
        } catch (MailException e) {
            log.error("Failed to send password reset email to {}: {}", toEmail, e.getMessage());
        }
    }

    @Async
    public void sendVerificationCode(String toEmail, String code) {
        if (loggedInsteadOfSent("verificación", toEmail, code)) {
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Your Codemon verification code");
            message.setText(
                    "Welcome to Codemon TCG!\n\n" +
                    "Your verification code is: " + code + "\n\n" +
                    "This code expires in 30 minutes.\n" +
                    "If you did not create an account, please ignore this email."
            );
            mailSender.send(message);
            log.info("Verification email sent to {}", toEmail);
        } catch (MailException e) {
            log.error("Failed to send verification email to {}: {}", toEmail, e.getMessage());
        }
    }

    /** Escribe el código en el log solo si el modo demo lo habilita y no hay usuario SMTP. */
    private boolean loggedInsteadOfSent(String kind, String toEmail, String code) {
        if (!logCodesWithoutSmtp || StringUtils.hasText(fromAddress)) {
            return false;
        }
        log.warn("[DEMO sin SMTP] Código de {} para {}: {}", kind, toEmail, code);
        return true;
    }
}
