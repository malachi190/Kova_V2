package com.kova.shared.ratelimit;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Bucket4j on its own Lettuce client, pointed at the same Redis as Spring Data (same connection
 * details). It is not borrowed from Spring's connection factory because that factory can stop and
 * restart its client (it is a Lifecycle bean), which would leave Bucket4j holding a closed connection.
 * Buckets expire from Redis once they are full again, so idle keys do not pile up.
 */
@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    @Bean(destroyMethod = "shutdown")
    RedisClient rateLimitRedisClient(DataRedisConnectionDetails redis) {
        DataRedisConnectionDetails.Standalone node = redis.getStandalone();
        RedisURI.Builder uri = RedisURI.builder().withHost(node.getHost()).withPort(node.getPort())
                .withDatabase(node.getDatabase()).withTimeout(Duration.ofSeconds(2));
        if (redis.getPassword() != null && !redis.getPassword().isEmpty()) {
            if (redis.getUsername() != null) {
                uri.withAuthentication(redis.getUsername(), redis.getPassword());
            } else {
                uri.withPassword(redis.getPassword().toCharArray());
            }
        }
        return RedisClient.create(uri.build());
    }

    /**
     * Connects on first use, not at startup, so the app can start (and report Redis as DOWN) while
     * Redis is unreachable. A failed connect is retried on the next request.
     */
    @Bean
    RateLimiter rateLimiter(RedisClient rateLimitRedisClient, RateLimitProperties properties) {
        return new RateLimiter(() -> Bucket4jLettuce.casBasedBuilder(rateLimitRedisClient)
                .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10)))
                .build()
                .withMapper(key -> key.getBytes(StandardCharsets.UTF_8)), properties);
    }

    @Bean
    WebMvcConfigurer rateLimitWebConfigurer(RateLimiter rateLimiter) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new RateLimitInterceptor(rateLimiter)).addPathPatterns("/api/**");
            }
        };
    }
}
