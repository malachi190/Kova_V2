package com.kova.notifications.infrastructure;

import com.kova.notifications.application.EmailSender;
import com.kova.shared.contact.EmailAddress;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP via Spring's {@link JavaMailSender}: Mailpit locally, Resend (or any SMTP provider) elsewhere.
 * The Kova logo is attached inline as {@code cid:kova-logo}, so it shows in Gmail/Outlook without
 * remote images (which many clients block by default, and which need a public host).
 */
@Component
class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private static final ClassPathResource LOGO = new ClassPathResource("email/kova-logo.png");

    private final JavaMailSender mail;
    private final String from;

    SmtpEmailSender(JavaMailSender mail, @Value("${kova.mail.from}") String from) {
        this.mail = mail;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String html) {
        try {
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(html, true);
            if (html.contains("cid:kova-logo")) {
                helper.addInline("kova-logo", LOGO, "image/png");
            }
            mail.send(message);
            log.info("Email sent to {}", EmailAddress.mask(to));
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not build email", e);
        }
    }
}
