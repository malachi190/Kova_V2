package com.kova.support;

import com.kova.notifications.application.EmailSender;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Puts {@link FlakyEmail} around the real email sender, in the one shared test context. */
@TestConfiguration(proxyBeanMethods = false)
public class FlakyEmailConfig {

    @Bean
    static BeanPostProcessor flakyEmail() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof EmailSender sender && !(bean instanceof FlakyEmail) ? new FlakyEmail(sender) : bean;
            }
        };
    }
}
