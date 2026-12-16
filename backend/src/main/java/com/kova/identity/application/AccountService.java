package com.kova.identity.application;

import com.kova.identity.domain.BuyerProfile;
import com.kova.identity.domain.OtpPurpose;
import com.kova.identity.domain.Role;
import com.kova.identity.domain.User;
import com.kova.identity.infrastructure.BuyerProfileRepository;
import com.kova.identity.infrastructure.UserRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in user's own account: profile, phone verification, "Become a seller". */
@Service
public class AccountService {

    public record Account(UUID id, String email, @Nullable String phone, boolean phoneVerified, Set<String> roles,
                          @Nullable String displayName) {
    }

    private final UserRepository users;
    private final BuyerProfileRepository buyerProfiles;
    private final OtpService otp;
    private final TokenService tokens;
    private final PasswordEncoder passwords;
    private final AuditTrail audit;
    private final Clock clock;

    public AccountService(UserRepository users, BuyerProfileRepository buyerProfiles, OtpService otp,
                          TokenService tokens, PasswordEncoder passwords, AuditTrail audit, Clock clock) {
        this.users = users;
        this.buyerProfiles = buyerProfiles;
        this.otp = otp;
        this.tokens = tokens;
        this.passwords = passwords;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Account get(UUID userId) {
        return toAccount(load(userId));
    }

    /**
     * A passwordless buyer adds a password and phone and gets the VENDOR role. Returns fresh tokens,
     * because the current access token still lists the old roles.
     */
    @Transactional
    public TokenPair becomeSeller(UUID userId, String password, String rawPhone) {
        User user = load(userId);
        if (user.has(Role.VENDOR) || user.hasPassword()) {
            throw KovaException.conflict("ALREADY_SELLER", "This account can already sell.");
        }
        if (user.has(Role.ADMIN)) {
            throw KovaException.forbidden("ADMIN_CANNOT_SELL", "Admin accounts cannot sell.");
        }
        String phone = AuthService.phone(rawPhone);
        ensurePhoneFree(phone, userId);
        user.becomeSeller(phone, passwords.encode(password), clock.instant());
        audit.record("identity.became-seller", userId, "user", userId, null, Map.of("roles", roleNames(user)));
        return tokens.startSession(user);
    }

    /** Sets the number (unverified if it changed) and texts a code to it. */
    @Transactional
    public void sendPhoneCode(UUID userId, String rawPhone) {
        User user = load(userId);
        String phone = AuthService.phone(rawPhone);
        ensurePhoneFree(phone, userId);
        user.changePhone(phone, clock.instant());
        otp.sendBySms(OtpPurpose.PHONE_VERIFY, phoneSubject(userId, phone), phone);
    }

    @Transactional
    public Account verifyPhone(UUID userId, String code) {
        User user = load(userId);
        if (user.phone() == null) {
            throw KovaException.badRequest("NO_PHONE", "Add a phone number first.");
        }
        // The code is tied to the number it was sent to, so changing the number voids it.
        otp.verify(OtpPurpose.PHONE_VERIFY, phoneSubject(userId, user.phone()), code);
        ensurePhoneFree(user.phone(), userId);
        user.verifyPhone(clock.instant());
        return toAccount(user);
    }

    private void ensurePhoneFree(String phone, UUID userId) {
        if (users.isPhoneVerifiedByAnother(phone, userId)) {
            throw KovaException.conflict("PHONE_TAKEN", "This phone number is already used by another account.");
        }
    }

    private User load(UUID userId) {
        return users.findById(userId).orElseThrow(() -> KovaException.notFound("USER_NOT_FOUND", "Account not found."));
    }

    private Account toAccount(User user) {
        String displayName = buyerProfiles.findById(user.id()).map(BuyerProfile::displayName).orElse(null);
        return new Account(user.id(), user.email(), user.phone(), user.isPhoneVerified(), roleNames(user), displayName);
    }

    private static Set<String> roleNames(User user) {
        return user.roles().stream().map(Enum::name).collect(Collectors.toCollection(java.util.TreeSet::new));
    }

    private static String phoneSubject(UUID userId, String phone) {
        return userId + ":" + phone;
    }

}
