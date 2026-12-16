package com.kova.notifications.application;

import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Fills the email templates in {@code templates/email/}. Those files are generated from React Email
 * components in {@code emails/} ({@code pnpm export}); never edit them by hand. Every template gets
 * {@code siteUrl} (the frontend) for its footer link.
 */
@Component
public class EmailTemplates {

    private final TemplateEngine engine;
    private final String siteUrl;

    EmailTemplates(TemplateEngine engine, @Value("${kova.security.frontend-origin}") String siteUrl) {
        this.engine = engine;
        this.siteUrl = siteUrl;
    }

    public String siteUrl() {
        return siteUrl;
    }

    public String render(String name, Map<String, ?> variables) {
        Map<String, Object> all = new HashMap<>(variables);
        all.put("siteUrl", siteUrl);
        Context context = new Context();
        context.setVariables(all);
        return engine.process("email/" + name, context);
    }
}
