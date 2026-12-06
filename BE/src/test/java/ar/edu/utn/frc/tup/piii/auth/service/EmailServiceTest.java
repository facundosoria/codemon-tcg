package ar.edu.utn.frc.tup.piii.auth.service;

import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private EmailService emailService;

    private void setFromAddress() {
        ReflectionTestUtils.setField(emailService, "fromAddress", "noreply@codemon.com");
    }

    private MimeMessage nuevoMensaje() {
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(message);
        return message;
    }

    private MimeMessage enviado() {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        return captor.getValue();
    }

    /** Devuelve las partes text/plain y text/html del mensaje multipart. */
    private static String[] partes(MimeMessage message) throws Exception {
        message.saveChanges();
        String[] resultado = new String[2];
        recorrer((Part) message, resultado);
        return resultado;
    }

    private static void recorrer(Part part, String[] resultado) throws Exception {
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                recorrer(multipart.getBodyPart(i), resultado);
            }
        } else if (part.isMimeType("text/plain")) {
            resultado[0] = (String) part.getContent();
        } else if (part.isMimeType("text/html")) {
            resultado[1] = (String) part.getContent();
        }
    }

    // --- send2FACode ---

    @Test
    void send2FACode_sendsHtmlAndTextInSpanishWithCodeAndExpiry() throws Exception {
        // Given
        setFromAddress();
        nuevoMensaje();

        // When
        emailService.send2FACode("user@test.com", "123456");

        // Then
        MimeMessage msg = enviado();
        assertThat(msg.getFrom()[0]).hasToString("noreply@codemon.com");
        assertThat(msg.getAllRecipients()[0]).hasToString("user@test.com");
        assertThat(msg.getSubject()).isEqualTo("Tu código de acceso a Codemon");
        String[] partes = partes(msg);
        assertThat(partes[0]).contains("123456").contains("5 minutos").contains("Si no fuiste vos");
        assertThat(partes[1]).contains("123456").contains("<table").contains("5 minutos")
                .contains("CODEMON").contains("Si no fuiste vos").doesNotContain("{{");
    }

    @Test
    void send2FACode_mailException_doesNotPropagate() {
        // Given
        setFromAddress();
        nuevoMensaje();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(MimeMessage.class));

        // When (should not throw)
        emailService.send2FACode("user@test.com", "123456");

        // Then
        verify(mailSender).send(any(MimeMessage.class));
    }

    // --- sendPasswordResetCode ---

    @Test
    void sendPasswordResetCode_sendsEmailWithUsernameAndCode() throws Exception {
        // Given
        setFromAddress();
        nuevoMensaje();

        // When
        emailService.sendPasswordResetCode("user@test.com", "ash", "654321");

        // Then
        MimeMessage msg = enviado();
        assertThat(msg.getAllRecipients()[0]).hasToString("user@test.com");
        assertThat(msg.getSubject()).contains("contraseña");
        String[] partes = partes(msg);
        assertThat(partes[0]).contains("ash").contains("654321").contains("30 minutos");
        assertThat(partes[1]).contains("Hola ash,").contains("654321").contains("30 minutos");
    }

    @Test
    void sendPasswordResetCode_escapesUsernameInHtml() throws Exception {
        // Given
        setFromAddress();
        nuevoMensaje();

        // When
        emailService.sendPasswordResetCode("user@test.com", "<script>x</script>", "654321");

        // Then
        String[] partes = partes(enviado());
        assertThat(partes[1]).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void sendPasswordResetCode_mailException_doesNotPropagate() {
        // Given
        setFromAddress();
        nuevoMensaje();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(MimeMessage.class));

        // When (should not throw)
        emailService.sendPasswordResetCode("user@test.com", "ash", "654321");

        // Then
        verify(mailSender).send(any(MimeMessage.class));
    }

    // --- sendVerificationCode ---

    @Test
    void sendVerificationCode_sendsEmailWithCode() throws Exception {
        // Given
        setFromAddress();
        nuevoMensaje();

        // When
        emailService.sendVerificationCode("user@test.com", "789012");

        // Then
        MimeMessage msg = enviado();
        assertThat(msg.getAllRecipients()[0]).hasToString("user@test.com");
        assertThat(msg.getSubject()).isEqualTo("Verificá tu cuenta de Codemon");
        String[] partes = partes(msg);
        assertThat(partes[0]).contains("789012").contains("30 minutos");
        assertThat(partes[1]).contains("789012").contains("Bienvenido");
    }

    @Test
    void sendVerificationCode_mailException_doesNotPropagate() {
        // Given
        setFromAddress();
        nuevoMensaje();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(MimeMessage.class));

        // When (should not throw)
        emailService.sendVerificationCode("user@test.com", "789012");

        // Then
        verify(mailSender).send(any(MimeMessage.class));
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
        nuevoMensaje();

        // When
        emailService.send2FACode("user@test.com", "778899");

        // Then
        verify(mailSender).send(any(MimeMessage.class));
        assertThat(output).doesNotContain("778899");
    }

    @Test
    void withoutDemoModeAndWithoutSmtp_neverLogsTheCode(CapturedOutput output) {
        // Given
        setDemoMode("", false);
        nuevoMensaje();
        nuevoMensaje();
        doThrow(new MailSendException("SMTP error")).when(mailSender).send(any(MimeMessage.class));

        // When
        emailService.sendVerificationCode("user@test.com", "990011");

        // Then
        verify(mailSender).send(any(MimeMessage.class));
        assertThat(output).doesNotContain("990011");
    }
}
