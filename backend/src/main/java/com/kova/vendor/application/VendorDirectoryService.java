package com.kova.vendor.application;

import com.kova.identity.api.UserDirectory;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.domain.BankStatus;
import com.kova.vendor.domain.VendorProfile;
import com.kova.vendor.domain.VendorTier;
import com.kova.vendor.infrastructure.VendorProfileRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class VendorDirectoryService implements VendorDirectory {

    private final VendorProfileRepository profiles;
    private final UserDirectory users;

    VendorDirectoryService(VendorProfileRepository profiles, UserDirectory users) {
        this.profiles = profiles;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorSummary> find(UUID vendorId) {
        return profiles.findById(vendorId).map(this::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorSummary> findByUserId(UUID userId) {
        return profiles.findByUserId(userId).map(this::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> idsByStoreName(String part, int limit) {
        String literal = part.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return profiles.idsByStoreName(literal, Limit.of(limit));
    }

    private boolean active(UUID userId) {
        return users.find(userId).map(UserDirectory.UserSummary::active).orElse(false);
    }

    private VendorSummary summary(VendorProfile p) {
        boolean bank = p.bankStatus() == BankStatus.VERIFIED;
        return new VendorSummary(p.id(), p.userId(), p.storeName(), p.canSell() && active(p.userId()), p.tier() == VendorTier.NEW,
                p.completedOrders(), bank ? p.recipientCode() : null, bank ? p.bankName() : null,
                bank ? VendorService.mask(p.accountNumber()) : null, bank ? p.accountName() : null, p.createdAt());
    }
}
