package com.kova.identity.application;

import com.kova.identity.domain.RefreshToken;
import com.kova.identity.domain.User;
import com.kova.identity.infrastructure.RefreshTokenRepository;
import com.kova.identity.infrastructure.UserRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.crypto.SecretHasher;
import com.kova.shared.id.UuidV7;
import com.kova.shared.security.SecurityConfig;
import com.kova.shared.security.SecurityProperties;
import com.kova.shared.web.ClientInfo;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues access tokens (15-min JWTs) and refresh tokens (30 days, rotated on every use).
 * <p>
 * <b>Rotation + reuse detection:</b> each refresh marks the presented token used and hands out a new one
 * in the same family. Seeing a used token again means two parties hold it (one of them a thief), so the
 * whole family is revoked and both must sign in again.
 */
@Service
public class TokenService {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);
    private static final int REFRESH_TOKEN_BYTES = 32;

    private final JwtEncoder jwtEncoder;
    private final RefreshTokenRepository refreshTokens;
    private final UserRepository users;
    private final SecretHasher hasher;
    private final SecurityProperties properties;
    private final AuditTrail audit;
    private final Clock clock;

    public TokenService(JwtEncoder jwtEncoder, RefreshTokenRepository refreshTokens, UserRepository users,
                        SecretHasher hasher, SecurityProperties properties, AuditTrail audit, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.hasher = hasher;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    /** New session: a new refresh token family. */
    @Transactional(propagation = Propagation.MANDATORY)
    public TokenPair startSession(User user) {
        return issue(user, UuidV7.generate(clock));
    }

    @Transactional(noRollbackFor = AuthException.class)
    public TokenPair refresh(String presentedToken) {
        Instant now = clock.instant();
        RefreshToken token = refreshTokens.findForUpdate(hash(presentedToken))
                .orElseThrow(AuthException::invalidRefreshToken);

        if (token.isRevoked() || token.isExpired(now)) {
            throw AuthException.invalidRefreshToken();
        }
        if (token.isUsed()) {
            refreshTokens.revokeFamily(token.familyId(), now, "REUSE_DETECTED");
            audit.record("auth.refresh-token-reuse", token.userId(), "user", token.userId(), null,
                    Map.of("familyId", token.familyId()));
            log.warn("Refresh token reuse for user {}; session family {} revoked", token.userId(), token.familyId());
            throw new AuthException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_REUSED",
                    "This session was signed out for your safety. Sign in again.");
        }

        User user = users.findById(token.userId()).orElseThrow(AuthException::invalidRefreshToken);
        if (!user.isActive()) {
            refreshTokens.revokeFamily(token.familyId(), now, "USER_DISABLED");
            throw AuthException.invalidRefreshToken();
        }
        token.markUsed(now);
        return issue(user, token.familyId()); // fresh roles, e.g. after "Become a seller"
    }

    /** Signs the user out everywhere (refresh tokens; access tokens still run out within minutes). */
    @Transactional
    public void revokeAll(UUID userId, String reason) {
        refreshTokens.revokeAllForUser(userId, clock.instant(), reason);
    }

    /** Sign out this session (its whole family). Unknown tokens are ignored: sign-out always succeeds. */
    @Transactional
    public void revoke(String presentedToken) {
        refreshTokens.findForUpdate(hash(presentedToken))
                .ifPresent(t -> refreshTokens.revokeFamily(t.familyId(), clock.instant(), "LOGOUT"));
    }

    private TokenPair issue(User user, UUID familyId) {
        Instant now = clock.instant();
        Instant accessExpires = now.plus(properties.accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(user.id().toString())
                .issuedAt(now)
                .expiresAt(accessExpires)
                .id(UUID.randomUUID().toString())
                .claim(SecurityConfig.ROLES_CLAIM, user.roles().stream().map(Enum::name).sorted().toList())
                .build();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        String refreshToken = SecretHasher.randomToken(REFRESH_TOKEN_BYTES);
        Instant refreshExpires = now.plus(properties.refreshTokenTtl());
        ClientInfo client = ClientInfo.current();
        refreshTokens.save(new RefreshToken(user.id(), familyId, hash(refreshToken), now, refreshExpires,
                client.ip(), client.userAgent()));
        return new TokenPair(accessToken, accessExpires, refreshToken, refreshExpires);
    }

    private String hash(String refreshToken) {
        return hasher.hash("refresh", refreshToken);
    }
}
