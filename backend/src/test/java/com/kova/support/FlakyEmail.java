package com.kova.support;

import com.kova.notifications.application.EmailRejectedException;
import com.kova.notifications.application.EmailSender;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.mail.MailSendException;

/**
 * Wraps the real email sender so a test can make sends to one address fail: refused for good, or
 * failing temporarily a set number of times. Everything else goes through untouched.
 */
public class FlakyEmail implements EmailSender {

    private final EmailSender real;
    private final Map<String, AtomicInteger> temporary = new ConcurrentHashMap<>();
    private final Map<String, Boolean> refused = new ConcurrentHashMap<>();

    public FlakyEmail(EmailSender real) {
        this.real = real;
    }

    public void refuse(String to) {
        refused.put(to, true);
    }

    public void failTemporarily(String to, int times) {
        temporary.put(to, new AtomicInteger(times));
    }

    @Override
    public void send(String to, String subject, String html) {
        if (refused.containsKey(to)) {
            throw new EmailRejectedException("550 test refusal", null);
        }
        AtomicInteger left = temporary.get(to);
        if (left != null && left.getAndDecrement() > 0) {
            throw new MailSendException("Connection reset (test)");
        }
        real.send(to, subject, html);
    }
}
