package com.kova.notifications.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

class SmtpEmailSenderTest {

    static MailSendException failed(Exception e) {
        return new MailSendException("Failed messages: " + e, null, Map.of(new Object(), e));
    }

    @Test
    void a5xxReplyIsPermanent() {
        assertThat(SmtpEmailSender.permanent(failed(new SendFailedException("550 Invalid `to` field.")))).isTrue();
        assertThat(SmtpEmailSender.permanent(failed(new SendFailedException("553-5.1.3 Bad recipient")))).isTrue();
        MessagingException wrapped = new MessagingException("send failed", new SendFailedException("550 No such user"));
        assertThat(SmtpEmailSender.permanent(failed(wrapped))).isTrue();
    }

    @Test
    void a4xxReplyOrConnectionProblemIsTemporary() {
        assertThat(SmtpEmailSender.permanent(failed(new SendFailedException("421 Try again later")))).isFalse();
        assertThat(SmtpEmailSender.permanent(failed(new SendFailedException("451 Rate limited; 550 later")))).isFalse();
        assertThat(SmtpEmailSender.permanent(new MailSendException("Mail server connection failed"))).isFalse();
        assertThat(SmtpEmailSender.permanent(failed(new MessagingException("Connection reset")))).isFalse();
    }
}
