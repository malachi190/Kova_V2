package com.kova.identity.application;

import com.kova.identity.api.UserDirectory;
import com.kova.identity.infrastructure.UserRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserDirectoryService implements UserDirectory {

    private final UserRepository users;

    UserDirectoryService(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> find(UUID userId) {
        return users.findById(userId).map(u -> new UserSummary(u.id(), u.email(), u.phone(), u.isPhoneVerified(),
                u.roles().stream().map(Enum::name).collect(Collectors.toUnmodifiableSet())));
    }
}
