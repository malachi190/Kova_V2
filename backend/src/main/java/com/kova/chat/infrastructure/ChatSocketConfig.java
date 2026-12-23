package com.kova.chat.infrastructure;

import com.kova.shared.security.SecurityProperties;
import java.security.Principal;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

/**
 * Live updates over STOMP (SYSTEM.md §17, ADR 0011). One way only: the server pushes to {@code /user/queue/chat};
 * messages are sent with a normal API call, so they get the same validation, limits and errors as everything else.
 * <p>
 * A browser can't put a header on a WebSocket request, so the access token comes in the STOMP CONNECT frame.
 * The socket is closed when that token expires; the page reconnects with a fresh one, and a suspended
 * person can't.
 */
@Configuration(proxyBeanMethods = false)
@Profile("api")
@EnableWebSocketMessageBroker
class ChatSocketConfig implements WebSocketMessageBrokerConfigurer {

    static final String SUBSCRIPTION = "/user/queue/chat";

    private static final Logger log = LoggerFactory.getLogger(ChatSocketConfig.class);

    record SocketUser(String getName) implements Principal {
        @Override
        public String getName() {
            return getName;
        }
    }

    private final SecurityProperties security;
    private final JwtDecoder tokens;
    private final TaskScheduler scheduler;
    private final Map<String, WebSocketSession> open = new ConcurrentHashMap<>();

    ChatSocketConfig(SecurityProperties security, JwtDecoder tokens, @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler) {
        this.security = security;
        this.tokens = tokens;
        this.scheduler = scheduler;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOrigins(security.frontendOrigin());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue").setHeartbeatValue(new long[] {20_000, 20_000}).setTaskScheduler(scheduler);
        registry.setUserDestinationPrefix("/user");
        registry.setPreservePublishOrder(true);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setMessageSizeLimit(8 * 1024).addDecoratorFactory(handler -> new Tracking(handler, open));
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (stomp != null && stomp.getCommand() != null) {
                    check(stomp);
                }
                return message;
            }
        });
    }

    private void check(StompHeaderAccessor stomp) {
        StompCommand command = stomp.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            Jwt token = token(stomp.getFirstNativeHeader("Authorization"));
            stomp.setUser(new SocketUser(token.getSubject()));
            closeAt(stomp.getSessionId(), token.getExpiresAt());
        } else if (command == StompCommand.SUBSCRIBE) {
            if (stomp.getUser() == null || !SUBSCRIPTION.equals(stomp.getDestination())) {
                throw new MessageDeliveryException("Not allowed");
            }
        } else if (command == StompCommand.SEND) {
            throw new MessageDeliveryException("Send messages through the API");
        }
    }

    private Jwt token(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            throw new MessageDeliveryException("Sign in first");
        }
        try {
            return tokens.decode(header.substring(7));
        } catch (JwtException e) {
            throw new MessageDeliveryException("Sign in first");
        }
    }

    private void closeAt(String sessionId, Instant when) {
        scheduler.schedule(() -> {
            WebSocketSession session = open.get(sessionId);
            if (session != null) {
                try {
                    session.close(CloseStatus.POLICY_VIOLATION.withReason("Token expired"));
                } catch (java.io.IOException e) {
                    log.debug("Closing socket {} failed", sessionId, e);
                }
            }
        }, when);
    }

    /** Remembers open sockets, so they can be closed when their token expires. */
    private static final class Tracking extends WebSocketHandlerDecorator {

        private final Map<String, WebSocketSession> open;

        Tracking(WebSocketHandler handler, Map<String, WebSocketSession> open) {
            super(handler);
            this.open = open;
        }

        @Override
        public void afterConnectionEstablished(WebSocketSession session) throws Exception {
            open.put(session.getId(), session);
            super.afterConnectionEstablished(session);
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
            open.remove(session.getId());
            super.afterConnectionClosed(session, status);
        }
    }
}
