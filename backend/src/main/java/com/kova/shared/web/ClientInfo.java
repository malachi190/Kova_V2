package com.kova.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * IP and user agent of the current HTTP request, or nulls outside a request (worker, CLI).
 * Behind Caddy the IP is correct because {@code server.forward-headers-strategy=framework} applies
 * {@code X-Forwarded-For} before we read it.
 */
public record ClientInfo(@Nullable String ip, @Nullable String userAgent) {

    public static final ClientInfo NONE = new ClientInfo(null, null);
    private static final int MAX_USER_AGENT = 300;

    public static ClientInfo current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String ua = request.getHeader("User-Agent");
            if (ua != null && ua.length() > MAX_USER_AGENT) {
                ua = ua.substring(0, MAX_USER_AGENT);
            }
            return new ClientInfo(request.getRemoteAddr(), ua);
        }
        return NONE;
    }
}
