package com.kova.vendor.infrastructure;

import com.kova.vendor.domain.VendorProfile;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Limit;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorProfileRepository extends JpaRepository<VendorProfile, UUID> {

    Optional<VendorProfile> findByUserId(UUID userId);

    Optional<VendorProfile> findByStoreNameIgnoreCase(String storeName);

    @Query("select p.id from VendorProfile p where lower(p.storeName) like lower(concat('%', :part, '%')) escape '\\'")
    List<UUID> idsByStoreName(String part, Limit limit);
}
