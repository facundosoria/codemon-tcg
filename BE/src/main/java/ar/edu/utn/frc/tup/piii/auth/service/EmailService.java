package ar.edu.utn.frc.tup.piii.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private static final String NL = System.lineSeparator();
    private static final String PLANTILLA = "mail/codigo.html";

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String fromAddress;

    // Solo true en el modo demo (docker-compose.demo.yml). Default false (seguro).
    @Value("${codemon.mail.log-codes-without-smtp:false}")
    private boolean logCodesWithoutSmtp;

    private String plantilla;

    @Async
    public void send2FACode(String toEmail, String code) {
        if (loggedInsteadOfSent("2FA", toEmail, code)) {
            return;
        }
        enviar("2FA", toEmail, "Tu código de acceso a Codemon",
                "Código de acceso",
                "Hola,",
                "Alguien está iniciando sesión en tu cuenta desde un lugar nuevo. "
                        + "Para confirmar que sos vos, ingresá este código:",
                code, TwoFactorService.CODE_EXPIRY_MINUTES,
                "Si no fuiste vos, ignorá este mail y cambiá tu contraseña.");
    }

    @Async
    public void sendPasswordResetCode(String toEmail, String username, String code) {
        enviar("recuperar contraseña", toEmail, "Codemon: recuperá tu contraseña",
                "Recuperar contraseña",
                "Hola " + username + ",",
                "Recibimos un pedido para restablecer la contraseña de tu cuenta. "
                        + "Ingresá este código para elegir una nueva:",
                code, PasswordResetService.CODE_EXPIRY_MINUTES,
                "Si no fuiste vos, ignorá este mail: tu contraseña no cambia.");
    }

    @Async
    public void sendVerificationCode(String toEmail, String code) {
        if (loggedInsteadOfSent("verificación", toEmail, code)) {
            return;
        }
        enviar("verificación", toEmail, "Verificá tu cuenta de Codemon",
                "Verificá tu cuenta",
                "¡Bienvenido a Codemon!",
                "Para activar tu cuenta, ingresá este código de verificación:",
                code, EmailVerificationService.CODE_EXPIRY_MINUTES,
                "Si no creaste una cuenta, ignorá este mail.");
    }

    /** Arma y envía un mail multipart (texto + HTML). Un fallo de envío se registra y no se propaga. */
    private void enviar(String kind, String toEmail, String asunto, String titulo, String saludo,
                        String intro, String code, int minutos, String aviso) {
        try {
            String vigencia = "Este código vence en " + minutos + " minutos y solo se puede usar una vez.";
            String texto = "Codemon: " + titulo + NL + NL + saludo + NL + NL + intro + NL + NL
                    + "    " + code + NL + NL + vigencia + NL + aviso + NL;
            String html = cargarPlantilla()
                    .replace("{{preheader}}", esc("Tu código es " + code + ". Vence en " + minutos + " minutos."))
                    .replace("{{titulo}}", esc(titulo))
                    .replace("{{saludo}}", esc(saludo))
                    .replace("{{intro}}", esc(intro))
                    .replace("{{codigo}}", esc(code))
                    .replace("{{vigencia}}", esc(vigencia))
                    .replace("{{aviso}}", esc(aviso))
                    .replace("{{pie}}", "Codemon TCG · Este es un mensaje automático, no lo respondas.");
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            if (StringUtils.hasText(fromAddress)) {
                helper.setFrom(fromAddress);
            }
            helper.setTo(toEmail);
            helper.setSubject(asunto);
            helper.setText(texto, html);
            mailSender.send(message);
            log.info("Email de {} enviado a {}", kind, toEmail);
        } catch (MailException | MessagingException e) {
            log.error("No se pudo enviar el email de {} a {}: {}", kind, toEmail, e.getMessage());
        }
    }

    private static String esc(String valor) {
        return HtmlUtils.htmlEscape(valor);
    }

    private String cargarPlantilla() {
        if (plantilla == null) {
            try (var in = new ClassPathResource(PLANTILLA).getInputStream()) {
                plantilla = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("No se pudo leer la plantilla " + PLANTILLA, e);
            }
        }
        return plantilla;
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
