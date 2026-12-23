package com.kova.identity.infrastructure;

import com.kova.identity.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    @Query("select u from User u where u.phone = :phone and u.phoneVerifiedAt is not null")
    Optional<User> findByVerifiedPhone(String phone);

    @Query("select count(u) > 0 from User u where u.phone = :phone and u.phoneVerifiedAt is not null and u.id <> :exceptId")
    boolean isPhoneVerifiedByAnother(String phone, UUID exceptId);

    java.util.List<User> findBySuspendedAtIsNotNullOrderBySuspendedAtDesc(org.springframework.data.domain.Limit limit);
}
