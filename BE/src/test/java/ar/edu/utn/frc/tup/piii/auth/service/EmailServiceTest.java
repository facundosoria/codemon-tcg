package ar.edu.utn.frc.tup.piii.auth.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private EmailService emailService;

    private void setFromAddress() {
        ReflectionTestUtils.setField(emailService, "fromAddress", "noreply@codemon.com");
    }

    // --- send2FACode ---

    @Test
    void send2FACode_sendsEmailWithCorrectFields() {
        // Given
        setFromAddress();

        // When
        emailService.send2FACode("user@test.com", "123456");

        // Then
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getFrom()).isEqualTo("noreply@codemon.com");
        assertThat(msg.getTo()).containsExactly("user@test.com");
        assertThat(msg.getSubject()).contains("login code");
        assertThat(msg.getText()).contains("123456");
    }

    @Test
    void send2FACode_mailException_doesNotPropagate() {
        // Given
        setFromAddress();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(SimpleMailMessage.class));

        // When (should not throw)
        emailService.send2FACode("user@test.com", "123456");

        // Then
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    // --- sendPasswordResetCode ---

    @Test
    void sendPasswordResetCode_sendsEmailWithUsernameAndCode() {
        // Given
        setFromAddress();

        // When
        emailService.sendPasswordResetCode("user@test.com", "ash", "654321");

        // Then
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getTo()).containsExactly("user@test.com");
        assertThat(msg.getSubject()).contains("Password Reset");
        assertThat(msg.getText()).contains("ash");
        assertThat(msg.getText()).contains("654321");
    }

    @Test
    void sendPasswordResetCode_mailException_doesNotPropagate() {
        // Given
        setFromAddress();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(SimpleMailMessage.class));

        // When (should not throw)
        emailService.sendPasswordResetCode("user@test.com", "ash", "654321");

        // Then
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    // --- sendVerificationCode ---

    @Test
    void sendVerificationCode_sendsEmailWithCode() {
        // Given
        setFromAddress();

        // When
        emailService.sendVerificationCode("user@test.com", "789012");

        // Then
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getTo()).containsExactly("user@test.com");
        assertThat(msg.getSubject()).contains("verification code");
        assertThat(msg.getText()).contains("789012");
    }

    @Test
    void sendVerificationCode_mailException_doesNotPropagate() {
        // Given
        setFromAddress();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(SimpleMailMessage.class));

        // When (should not throw)
        emailService.sendVerificationCode("user@test.com", "789012");

        // Then
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    // --- modo demo sin SMTP ---

    private void setDemoMode(String smtpUser, boolean logCodes) {
        ReflectionTestUtils.setField(emailService, "fromAddress", smtpUser);
        ReflectionTestUtils.setField(emailService, "logCodesWithoutSmtp", logCodes);
    }

    @Test
    void demoModeWithoutSmtp_logsVerificationAnd2FACodesInsteadOfSending(CapturedOutput output) {
        // Given
        setDemoMode("", true);

        // When
        emailService.sendVerificationCode("user@test.com", "112233");
        emailService.send2FACode("user@test.com", "445566");

        // Then
        verifyNoInteractions(mailSender);
        assertThat(output).contains("112233").contains("445566");
    }

    @Test
    void demoModeWithSmtpConfigured_sendsAndDoesNotLogTheCode(CapturedOutput output) {
        // Given
        setDemoMode("noreply@codemon.com", true);

        // When
        emailService.send2FACode("user@test.com", "778899");

        // Then
        verify(mailSender).send(any(SimpleMailMessage.class));
        assertThat(output).doesNotContain("778899");
    }

    @Test
    void withoutDemoModeAndWithoutSmtp_neverLogsTheCode(CapturedOutput output) {
        // Given
        setDemoMode("", false);
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(SimpleMailMessage.class));

        // When
        emailService.sendVerificationCode("user@test.com", "990011");

        // Then
        verify(mailSender).send(any(SimpleMailMessage.class));
        assertThat(output).doesNotContain("990011");
    }
}
