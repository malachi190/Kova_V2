package com.kova.vendor.infrastructure;

import com.kova.vendor.domain.VendorProfile;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorProfileRepository extends JpaRepository<VendorProfile, UUID> {

    Optional<VendorProfile> findByUserId(UUID userId);

    Optional<VendorProfile> findByStoreNameIgnoreCase(String storeName);
}
