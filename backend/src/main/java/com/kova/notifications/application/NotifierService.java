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
    private final SmsSender sms;
    private final TemplateEngine templates;

    NotifierService(EmailSender email, SmsSender sms, TemplateEngine templates) {
        this.email = email;
        this.sms = sms;
        this.templates = templates;
    }

    @Override
    public void sendOtpEmail(String to, String code, String purpose, Duration validFor) {
        String html = render("email/otp", Map.of("code", code, "purpose", purpose, "minutes", validFor.toMinutes()));
        email.send(to, code + " is your Kova code", html);
    }

    @Override
    public void sendOtpSms(String phoneE164, String code, Duration validFor) {
        sms.send(phoneE164, "Your Kova code is " + code + ". It expires in " + validFor.toMinutes()
                + " minutes. Never share it with anyone, including Kova staff.");
    }

    String render(String template, Map<String, Object> variables) {
        Context context = new Context();
        context.setVariables(variables);
        return templates.process(template, context);
    }
}
