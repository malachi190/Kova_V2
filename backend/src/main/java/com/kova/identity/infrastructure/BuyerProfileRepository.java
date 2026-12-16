package com.kova.identity.infrastructure;

import com.kova.identity.domain.BuyerProfile;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BuyerProfileRepository extends JpaRepository<BuyerProfile, UUID> {
}
