package com.kova.notifications.application;

import com.kova.notifications.api.Notifier;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
class NotifierService implements Notifier {

    private final EmailSender email;
    private final EmailTemplates templates;

    NotifierService(EmailSender email, EmailTemplates templates) {
        this.email = email;
        this.templates = templates;
    }

    @Override
    public void sendOtpEmail(String to, String code, String purpose, Duration validFor) {
        String html = templates.render("otp", Map.of("code", code, "purpose", purpose, "minutes", validFor.toMinutes()));
        email.send(to, code + " is your Kova code", html);
    }
}
