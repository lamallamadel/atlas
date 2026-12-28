package com.example.backend.branding;

import com.example.backend.entity.EmailProviderConfig;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.util.Optional;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Essai d'envoi par le serveur d'e-mail de l'agence (SF-13, EX-MB-006), tout de suite et sans file
 * : l'administrateur voit à l'écran si l'adresse, le serveur et le mot de passe conviennent.
 * Renvoie la raison d'un échec, en français, ou vide quand l'e-mail est parti.
 */
@Component
public class SmtpTester {

    private static final Logger log = LoggerFactory.getLogger(SmtpTester.class);
    private static final String TIMEOUT_MS = "15000";

    public Optional<String> send(EmailProviderConfig config, String to) {
        Properties props = new Properties();
        props.put("mail.smtp.host", config.getSmtpHost());
        props.put("mail.smtp.port", String.valueOf(config.getSmtpPort()));
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.timeout", TIMEOUT_MS);
        props.put("mail.smtp.connectiontimeout", TIMEOUT_MS);
        props.put("mail.smtp.writetimeout", TIMEOUT_MS);
        props.put("mail.smtp.ssl.protocols", "TLSv1.2 TLSv1.3");
        props.put("mail.smtp.ssl.checkserveridentity", "true");
        if (Boolean.TRUE.equals(config.getUseSsl())) {
            props.put("mail.smtp.ssl.enable", "true");
        } else {
            props.put("mail.smtp.starttls.enable", "true");
            props.put("mail.smtp.starttls.required", "true");
        }
        Session session = Session.getInstance(props);
        try {
            MimeMessage m = new MimeMessage(session);
            String name = config.getFromName();
            m.setFrom(
                    name == null || name.isBlank()
                            ? new InternetAddress(config.getFromEmail())
                            : new InternetAddress(config.getFromEmail(), name, "UTF-8"));
            m.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
            if (config.getReplyToEmail() != null) {
                m.setReplyTo(InternetAddress.parse(config.getReplyToEmail()));
            }
            m.setSubject("Essai d'envoi depuis Atlas", "UTF-8");
            m.setText(
                    "Cet e-mail confirme que les messages à vos clients partiront de "
                            + config.getFromEmail()
                            + ".",
                    "UTF-8");
            Transport.send(m, config.getSmtpUsername(), config.getSmtpPasswordEncrypted());
            return Optional.empty();
        } catch (AuthenticationFailedException e) {
            return Optional.of("le serveur a refusé l'identifiant ou le mot de passe.");
        } catch (MessagingException | UnsupportedEncodingException e) {
            log.info("Essai SMTP de {} en échec : {}", config.getOrgId(), e.getMessage());
            return Optional.of(
                    "le serveur "
                            + config.getSmtpHost()
                            + " n'a pas accepté l'envoi. Vérifiez le serveur, le port et la"
                            + " sécurité.");
        }
    }
}
