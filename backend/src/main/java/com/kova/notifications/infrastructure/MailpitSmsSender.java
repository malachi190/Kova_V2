package com.kova.notifications.infrastructure;

import com.kova.notifications.application.EmailSender;
import com.kova.notifications.application.SmsSender;
import com.kova.shared.contact.PhoneNumber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Simulated SMS until there is a Termii key: each SMS becomes an email to
 * {@code <digits>@sms.kova.local}, so you read it in Mailpit next to the emails. No code is ever logged.
 */
@Component
@ConditionalOnProperty(name = "kova.sms.provider", havingValue = "mailpit")
class MailpitSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(MailpitSmsSender.class);

    private final EmailSender email;

    MailpitSmsSender(EmailSender email) {
        this.email = email;
    }

    @Override
    public void send(String phoneE164, String text) {
        String to = phoneE164.replace("+", "") + "@sms.kova.local";
        email.send(to, "SMS to " + phoneE164, "<pre>" + HtmlUtils.htmlEscape(text) + "</pre>");
        log.info("Simulated SMS to {}", PhoneNumber.mask(phoneE164));
    }
}
