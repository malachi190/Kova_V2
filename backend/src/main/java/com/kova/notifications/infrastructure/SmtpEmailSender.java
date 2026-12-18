package com.kova.notifications.infrastructure;

import com.kova.notifications.application.EmailSender;
import com.kova.shared.contact.EmailAddress;
import com.kova.notifications.application.EmailRejectedException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import java.util.regex.Pattern;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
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

    private static final Pattern PERMANENT_REPLY = Pattern.compile("^\\s*5\\d\\d[ -]");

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
        } catch (MailException e) {
            if (permanent(e)) {
                throw new EmailRejectedException(EmailAddress.mask(to) + ": " + reason(e), e);
            }
            throw e;
        }
    }

    /** An SMTP 5xx reply anywhere in the failure: the server said no for good (4xx = try later). */
    static boolean permanent(Throwable error) {
        for (Throwable t = error; t != null; t = next(t)) {
            // The SMTP reply comes first in the message: "550 Invalid `to` field…"
            if (t instanceof SendFailedException && t.getMessage() != null && PERMANENT_REPLY.matcher(t.getMessage()).find()) {
                return true;
            }
            if (t instanceof MailSendException send) {
                for (Exception failed : send.getFailedMessages().values()) {
                    if (permanent(failed)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static Throwable next(Throwable t) {
        if (t instanceof MessagingException m && m.getNextException() != null && m.getNextException() != t) {
            return m.getNextException();
        }
        return t.getCause() == t ? null : t.getCause();
    }

    private static String reason(Throwable e) {
        String message = String.valueOf(e.getMessage());
        int failed = message.indexOf("Exception: ");
        return (failed >= 0 ? message.substring(failed + 11) : message).lines().findFirst().orElse("").strip();
    }
}
