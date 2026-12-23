package com.kova.identity.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A person with a Kova account. Buyers have no password (email code login); vendors and admins do.
 * State changes go through methods so the rules live in one place.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    private String email;
    private @Nullable Instant emailVerifiedAt;
    private @Nullable String phone;
    private @Nullable Instant phoneVerifiedAt;
    private @Nullable String passwordHash;
    private @Nullable String totpSecretEncrypted;
    private @Nullable Long totpLastStep;

    @Enumerated(EnumType.STRING)
    private UserStatus status;

    private int failedLogins;
    private @Nullable Instant lockedUntil;
    private @Nullable Instant lastLoginAt;
    private @Nullable Instant suspendedAt;
    private @Nullable String suspendedReason;
    private Instant createdAt;
    private Instant updatedAt;

    @Version
    private long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role")
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = EnumSet.noneOf(Role.class);

    protected User() {
        // for JPA
    }

    private User(String email, Instant now) {
        this.id = UuidV7.generate();
        this.email = email;
        this.status = UserStatus.ACTIVE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** A buyer who just proved they own the email with a code. */
    public static User verifiedBuyer(String email, Instant now) {
        User user = new User(email, now);
        user.emailVerifiedAt = now;
        user.roles.add(Role.BUYER);
        return user;
    }

    /** A vendor sign-up waiting for the email code. Vendors can also buy. */
    public static User pendingVendor(String email, String phone, String passwordHash, Instant now) {
        User user = new User(email, now);
        user.phone = phone;
        user.passwordHash = passwordHash;
        user.roles.add(Role.VENDOR);
        user.roles.add(Role.BUYER);
        return user;
    }

    public static User admin(String email, String passwordHash, String totpSecretEncrypted, Instant now) {
        User user = new User(email, now);
        user.emailVerifiedAt = now;
        user.passwordHash = passwordHash;
        user.totpSecretEncrypted = totpSecretEncrypted;
        user.roles.add(Role.ADMIN);
        return user;
    }

    /** Someone retried sign-up before verifying: take the latest password and phone. */
    public void restartVendorSignup(String phone, String passwordHash, Instant now) {
        if (isEmailVerified()) {
            throw new IllegalStateException("Account already verified");
        }
        this.phone = phone;
        this.phoneVerifiedAt = null;
        this.passwordHash = passwordHash;
        touch(now);
    }

    public void verifyEmail(Instant now) {
        if (emailVerifiedAt == null) {
            emailVerifiedAt = now;
            touch(now);
        }
    }

    /** "Become a seller": a passwordless buyer sets a password and phone and gets the VENDOR role. */
    public void becomeSeller(String phone, String passwordHash, Instant now) {
        if (hasPassword()) {
            throw new IllegalStateException("Account already has a password");
        }
        changePhone(phone, now);
        this.passwordHash = passwordHash;
        roles.add(Role.VENDOR);
        roles.add(Role.BUYER);
        touch(now);
    }

    /** Forgot password: a new password, and any lock from failed attempts is lifted. */
    public void resetPassword(String passwordHash, Instant now) {
        if (!hasPassword()) {
            throw new IllegalStateException("Account signs in without a password");
        }
        this.passwordHash = passwordHash;
        this.failedLogins = 0;
        this.lockedUntil = null;
        touch(now);
    }

    public void grant(Role role, Instant now) {
        if (roles.add(role)) {
            touch(now);
        }
    }

    /** A new number starts unverified; an unchanged number keeps its verification. */
    public void changePhone(String newPhone, Instant now) {
        if (!newPhone.equals(phone)) {
            phone = newPhone;
            phoneVerifiedAt = null;
            touch(now);
        }
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** @return true if this failure locked the account */
    public boolean recordFailedLogin(Instant now, int maxFailures, Duration lockFor) {
        failedLogins++;
        touch(now);
        if (failedLogins >= maxFailures) {
            failedLogins = 0;
            lockedUntil = now.plus(lockFor);
            return true;
        }
        return false;
    }

    public void recordSuccessfulLogin(Instant now) {
        failedLogins = 0;
        lockedUntil = null;
        lastLoginAt = now;
        touch(now);
    }

    /** An admin blocks the account: no sign-in, no refresh, until reinstated. */
    public void suspend(String reason, Instant now) {
        status = UserStatus.DISABLED;
        suspendedAt = now;
        suspendedReason = reason;
        touch(now);
    }

    public void reinstate(Instant now) {
        status = UserStatus.ACTIVE;
        suspendedAt = null;
        suspendedReason = null;
        touch(now);
    }

    public @Nullable Instant suspendedAt() {
        return suspendedAt;
    }

    public @Nullable String suspendedReason() {
        return suspendedReason;
    }

    public void acceptTotpStep(long step, Instant now) {
        totpLastStep = step;
        touch(now);
    }

    private void touch(Instant now) {
        updatedAt = now;
    }

    public UUID id() {
        return id;
    }

    public String email() {
        return email;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public @Nullable String phone() {
        return phone;
    }

    public boolean isPhoneVerified() {
        return phoneVerifiedAt != null;
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }

    public @Nullable String passwordHash() {
        return passwordHash;
    }

    public @Nullable String totpSecretEncrypted() {
        return totpSecretEncrypted;
    }

    public long totpLastStep() {
        return totpLastStep == null ? -1 : totpLastStep;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public @Nullable Instant lockedUntil() {
        return lockedUntil;
    }

    public Set<Role> roles() {
        return Collections.unmodifiableSet(roles);
    }

    public boolean has(Role role) {
        return roles.contains(role);
    }
}
