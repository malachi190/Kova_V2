package com.kova.vendor.application;

import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.domain.BankStatus;
import com.kova.vendor.domain.VendorProfile;
import com.kova.vendor.domain.VendorTier;
import com.kova.vendor.infrastructure.VendorProfileRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class VendorDirectoryService implements VendorDirectory {

    private final VendorProfileRepository profiles;

    VendorDirectoryService(VendorProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorSummary> find(UUID vendorId) {
        return profiles.findById(vendorId).map(VendorDirectoryService::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorSummary> findByUserId(UUID userId) {
        return profiles.findByUserId(userId).map(VendorDirectoryService::summary);
    }

    static VendorSummary summary(VendorProfile p) {
        boolean bank = p.bankStatus() == BankStatus.VERIFIED;
        return new VendorSummary(p.id(), p.userId(), p.storeName(), p.canSell(), p.tier() == VendorTier.NEW,
                p.completedOrders(), bank ? p.recipientCode() : null, bank ? p.bankName() : null,
                bank ? VendorService.mask(p.accountNumber()) : null, bank ? p.accountName() : null);
    }
}
