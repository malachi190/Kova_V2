package com.kova.identity.application;

import com.kova.identity.api.IdentityEvents;
import com.kova.identity.domain.BuyerProfile;
import com.kova.identity.domain.OtpPurpose;
import com.kova.identity.domain.Role;
import com.kova.identity.domain.Totp;
import com.kova.identity.domain.User;
import com.kova.identity.infrastructure.BuyerProfileRepository;
import com.kova.identity.infrastructure.UserRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.contact.EmailAddress;
import com.kova.shared.contact.PhoneNumber;
import com.kova.shared.crypto.FieldEncryptor;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The three ways in (SYSTEM.md §8.2):
 * <ul>
 *   <li><b>Vendor:</b> sign up with email + phone + password, confirm the emailed code, then sign in
 *       with email + password. The phone is stored unverified until SMS arrives (SYSTEM.md §24).</li>
 *   <li><b>Buyer:</b> no password. Email → 6-digit code → signed in. The account is created on first use.</li>
 *   <li><b>Admin:</b> created by the CLI only; signs in with email + password + authenticator code.</li>
 * </ul>
 * Five wrong passwords (or admin codes) lock the account for 15 minutes.
 */
@Service
public class AuthService {

    private final UserRepository users;
    private final BuyerProfileRepository buyerProfiles;
    private final OtpService otp;
    private final TokenService tokens;
    private final PasswordEncoder passwords;
    private final FieldEncryptor encryptor;
    private final AuditTrail audit;
    private final Outbox outbox;
    private final IdentityProperties properties;
    private final Clock clock;
    /** Checked when the user does not exist, so "no such user" takes as long as "wrong password". */
    private final String dummyHash;

    public AuthService(UserRepository users, BuyerProfileRepository buyerProfiles, OtpService otp,
                       TokenService tokens, PasswordEncoder passwords, FieldEncryptor encryptor, AuditTrail audit,
                       Outbox outbox, IdentityProperties properties, Clock clock) {
        this.users = users;
        this.buyerProfiles = buyerProfiles;
        this.otp = otp;
        this.tokens = tokens;
        this.passwords = passwords;
        this.encryptor = encryptor;
        this.audit = audit;
        this.outbox = outbox;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwords.encode("timing-equalizer");
    }

    // ---- Vendor ---------------------------------------------------------------------------------

    /** Creates (or restarts) an unverified vendor account and emails a code. */
    @Transactional
    public void startVendorSignup(String rawEmail, String rawPhone, String password) {
        String email = email(rawEmail);
        String phone = phone(rawPhone);
        Instant now = clock.instant();

        Optional<User> existing = users.findByEmail(email);
        if (existing.isPresent() && existing.get().isEmailVerified()) {
            throw KovaException.conflict("EMAIL_TAKEN",
                    "An account with this email already exists. Sign in, then use \"Become a seller\".");
        }
        if (users.findByVerifiedPhone(phone).isPresent()) {
            throw KovaException.conflict("PHONE_TAKEN", "This phone number is already used by another account.");
        }

        String hash = passwords.encode(password);
        existing.ifPresentOrElse(
                user -> user.restartVendorSignup(phone, hash, now),
                () -> users.save(User.pendingVendor(email, phone, hash, now)));
        otp.sendByEmail(OtpPurpose.VENDOR_SIGNUP, email, email);
    }

    @Transactional
    public TokenPair completeVendorSignup(String rawEmail, String code) {
        String email = email(rawEmail);
        otp.verify(OtpPurpose.VENDOR_SIGNUP, email, code);
        User user = users.findByEmail(email).orElseThrow(AuthException::invalidCode);
        Instant now = clock.instant();
        user.verifyEmail(now);
        ensureBuyerProfile(user, now);
        user.recordSuccessfulLogin(now);
        return tokens.startSession(user);
    }

    /** Email + password. For vendors (and buyers who became sellers). Not for admins. */
    @Transactional(noRollbackFor = AuthException.class)
    public TokenPair passwordLogin(String rawEmail, String password) {
        Instant now = clock.instant();
        String email = normalizeOrNull(rawEmail);
        User user = email == null ? null : users.findByEmail(email).orElse(null);
        if (user == null || !user.hasPassword() || user.has(Role.ADMIN)) {
            passwords.matches(password, dummyHash);
            throw AuthException.invalidCredentials();
        }
        checkCanSignIn(user, now);
        if (!passwords.matches(password, user.passwordHash())) {
            failLogin(user, now);
        }
        if (!user.isEmailVerified()) {
            throw new AuthException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Confirm your email first. Sign up again with the same email to get a new code.");
        }
        user.recordSuccessfulLogin(now);
        return tokens.startSession(user);
    }

    // ---- Forgot password ------------------------------------------------------------------------

    /**
     * Emails a reset code, but only to an active, non-admin account with a password. The caller
     * always gets the same answer, so this cannot be used to find out who has an account. Admins
     * are left out: an email alone must not undo their authenticator-protected sign-in (CLI instead).
     */
    public void sendPasswordResetCode(String rawEmail) {
        String email = email(rawEmail);
        users.findByEmail(email)
                .filter(u -> u.hasPassword() && u.isActive() && !u.has(Role.ADMIN))
                .ifPresent(u -> otp.sendByEmail(OtpPurpose.PASSWORD_RESET, email, email));
    }

    /**
     * Checks the code, sets the new password, signs out every other device and signs this one in.
     * Proving the code also proves the email, so an unconfirmed sign-up becomes confirmed.
     */
    @Transactional
    public TokenPair resetPassword(String rawEmail, String code, String newPassword) {
        String email = email(rawEmail);
        otp.verify(OtpPurpose.PASSWORD_RESET, email, code);
        User user = users.findByEmail(email)
                .filter(u -> u.hasPassword() && !u.has(Role.ADMIN))
                .orElseThrow(AuthException::invalidCode);
        if (!user.isActive()) {
            throw accountDisabled();
        }
        Instant now = clock.instant();
        user.resetPassword(passwords.encode(newPassword), now);
        user.verifyEmail(now);
        tokens.revokeAll(user.id(), "PASSWORD_RESET");
        audit.record("auth.password-reset", user.id(), "user", user.id(), null, null);
        // Same transaction as the new password, so the "was this you?" email can't be lost.
        outbox.publish(IdentityEvents.PASSWORD_CHANGED, Map.of("userId", user.id(), "changedAt", now));
        user.recordSuccessfulLogin(now);
        return tokens.startSession(user);
    }

    // ---- Buyer ----------------------------------------------------------------------------------

    /** Always "sent", whether or not the account exists, so this cannot be used to probe for emails. */
    public void sendBuyerCode(String rawEmail) {
        String email = email(rawEmail);
        otp.sendByEmail(OtpPurpose.BUYER_LOGIN, email, email);
    }

    @Transactional
    public TokenPair buyerLogin(String rawEmail, String code) {
        String email = email(rawEmail);
        otp.verify(OtpPurpose.BUYER_LOGIN, email, code);
        Instant now = clock.instant();

        User user = users.findByEmail(email).orElseGet(() -> users.save(User.verifiedBuyer(email, now)));
        if (user.hasPassword()) {
            // A code alone must not open an account that is protected by a password (vendors hold money).
            throw new AuthException(HttpStatus.FORBIDDEN, "PASSWORD_LOGIN_REQUIRED",
                    "This account signs in with a password.");
        }
        if (!user.isActive()) {
            throw accountDisabled();
        }
        user.verifyEmail(now);
        user.grant(Role.BUYER, now);
        ensureBuyerProfile(user, now);
        user.recordSuccessfulLogin(now);
        return tokens.startSession(user);
    }

    // ---- Admin ----------------------------------------------------------------------------------

    @Transactional(noRollbackFor = AuthException.class)
    public TokenPair adminLogin(String rawEmail, String password, String totpCode) {
        Instant now = clock.instant();
        String email = normalizeOrNull(rawEmail);
        User user = email == null ? null : users.findByEmail(email).filter(u -> u.has(Role.ADMIN)).orElse(null);
        if (user == null) {
            passwords.matches(password, dummyHash);
            throw AuthException.invalidCredentials();
        }
        checkCanSignIn(user, now);
        if (!passwords.matches(password, user.passwordHash())) {
            failLogin(user, now);
        }
        String secret = encryptor.decrypt(AdminProvisioning.TOTP_CONTEXT, user.totpSecretEncrypted());
        OptionalLong step = Totp.verify(secret, totpCode, now, user.totpLastStep());
        if (step.isEmpty()) {
            failLogin(user, now);
        }
        user.acceptTotpStep(step.getAsLong(), now);
        user.recordSuccessfulLogin(now);
        audit.record("admin.login", user.id(), "user", user.id(), null, null);
        return tokens.startSession(user);
    }

    // ---- helpers --------------------------------------------------------------------------------

    private void checkCanSignIn(User user, Instant now) {
        if (!user.isActive()) {
            throw accountDisabled();
        }
        if (user.isLocked(now)) {
            throw new AuthException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                    "Too many failed attempts. Try again after " + user.lockedUntil() + ".");
        }
    }

    /** Counts the failure (committed despite the exception) and always throws. */
    private void failLogin(User user, Instant now) {
        boolean locked = user.recordFailedLogin(now, properties.maxFailedLogins(), properties.lockDuration());
        if (locked) {
            audit.record("auth.account-locked", user.id(), "user", user.id(), null,
                    Map.of("lockedUntil", user.lockedUntil()));
        }
        throw AuthException.invalidCredentials();
    }

    private void ensureBuyerProfile(User user, Instant now) {
        if (!buyerProfiles.existsById(user.id())) {
            buyerProfiles.save(new BuyerProfile(user.id(), BuyerProfile.displayNameFromEmail(user.email()), now));
        }
    }

    private static AuthException accountDisabled() {
        return new AuthException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "This account is suspended. Check your email for the reason.");
    }

    static String email(String raw) {
        try {
            return EmailAddress.normalize(raw);
        } catch (IllegalArgumentException e) {
            throw KovaException.badRequest("INVALID_EMAIL", "Enter a valid email address.");
        }
    }

    static String phone(String raw) {
        try {
            return PhoneNumber.normalize(raw);
        } catch (IllegalArgumentException e) {
            throw KovaException.badRequest("INVALID_PHONE", "Enter a valid Nigerian phone number.");
        }
    }

    private static String normalizeOrNull(String raw) {
        try {
            return EmailAddress.normalize(raw);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
