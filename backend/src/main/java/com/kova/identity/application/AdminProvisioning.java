package com.kova.identity.application;

import com.kova.identity.domain.Totp;
import com.kova.identity.domain.User;
import com.kova.identity.infrastructure.UserRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.crypto.FieldEncryptor;
import com.kova.shared.crypto.SecretHasher;
import com.kova.shared.error.KovaException;
import java.time.Clock;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates admin accounts. Only reachable from the CLI ({@code AdminCli}); there is no public admin sign-up. */
@Service
public class AdminProvisioning {

    static final String TOTP_CONTEXT = "identity.totp";

    /** Shown once by the CLI, never stored in plain text. */
    public record AdminCredentials(String email, String password, String totpSecret, String otpauthUri) {
    }

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final FieldEncryptor encryptor;
    private final AuditTrail audit;
    private final IdentityProperties properties;
    private final Clock clock;

    public AdminProvisioning(UserRepository users, PasswordEncoder passwords, FieldEncryptor encryptor,
                             AuditTrail audit, IdentityProperties properties, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.encryptor = encryptor;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public AdminCredentials createAdmin(String rawEmail) {
        String email = AuthService.email(rawEmail);
        if (users.findByEmail(email).isPresent()) {
            throw KovaException.conflict("EMAIL_TAKEN", "An account with this email already exists.");
        }
        String password = SecretHasher.randomToken(18);
        String secret = Totp.newSecret();
        User admin = users.save(User.admin(email, passwords.encode(password),
                encryptor.encrypt(TOTP_CONTEXT, secret), clock.instant()));
        audit.record("admin.created", null, "user", admin.id(), null, Map.of("email", email));
        return new AdminCredentials(email, password, secret, Totp.otpauthUri(properties.totpIssuer(), email, secret));
    }
}
