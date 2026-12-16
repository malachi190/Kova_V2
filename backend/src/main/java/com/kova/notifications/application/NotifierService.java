package com.kova.notifications.application;

import com.kova.notifications.api.Notifier;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

@Service
class NotifierService implements Notifier {

    private final EmailSender email;
    private final TemplateEngine templates;

    NotifierService(EmailSender email, TemplateEngine templates) {
        this.email = email;
        this.templates = templates;
    }

    @Override
    public void sendOtpEmail(String to, String code, String purpose, Duration validFor) {
        String html = render("email/otp", Map.of("code", code, "purpose", purpose, "minutes", validFor.toMinutes()));
        email.send(to, code + " is your Kova code", html);
    }

    String render(String template, Map<String, Object> variables) {
        Context context = new Context();
        context.setVariables(variables);
        return templates.process(template, context);
    }
}
