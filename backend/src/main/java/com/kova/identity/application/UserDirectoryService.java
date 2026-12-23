package com.kova.identity.application;

import com.kova.identity.api.UserDirectory;
import com.kova.shared.contact.EmailAddress;
import com.kova.identity.domain.BuyerProfile;
import com.kova.identity.domain.User;
import com.kova.identity.infrastructure.BuyerProfileRepository;
import com.kova.identity.infrastructure.UserRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserDirectoryService implements UserDirectory {

    private final UserRepository users;
    private final BuyerProfileRepository profiles;

    UserDirectoryService(UserRepository users, BuyerProfileRepository profiles) {
        this.users = users;
        this.profiles = profiles;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> find(UUID userId) {
        return users.findById(userId).map(UserDirectoryService::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findByEmail(String email) {
        try {
            return users.findByEmail(EmailAddress.normalize(email)).map(UserDirectoryService::summary);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String publicName(UUID userId) {
        String[] parts = profiles.findById(userId).map(BuyerProfile::displayName).orElse("Kova buyer").strip().split("\\s+");
        return parts.length == 1 ? parts[0] : parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
    }

    private static UserSummary summary(User u) {
        return new UserSummary(u.id(), u.email(), u.phone(), u.isPhoneVerified(),
                u.roles().stream().map(Enum::name).collect(Collectors.toUnmodifiableSet()), u.isActive());
    }
}
