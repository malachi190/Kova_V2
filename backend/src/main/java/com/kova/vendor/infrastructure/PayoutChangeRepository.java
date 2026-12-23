package com.kova.vendor.infrastructure;

import com.kova.vendor.domain.PayoutChange;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PayoutChangeRepository extends JpaRepository<PayoutChange, UUID> {

    /** Row lock: the seller cancelling and an admin deciding take turns. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PayoutChange c WHERE c.id = :id")
    Optional<PayoutChange> lock(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PayoutChange c WHERE c.vendorId = :vendorId AND c.status = com.kova.vendor.domain.PayoutChange.Status.PENDING")
    Optional<PayoutChange> lockPending(UUID vendorId);

    boolean existsByVendorIdAndStatus(UUID vendorId, PayoutChange.Status status);

    Optional<PayoutChange> findFirstByVendorIdOrderByRequestedAtDesc(UUID vendorId);

    List<PayoutChange> findByStatusOrderByRequestedAt(PayoutChange.Status status, Limit limit);

    List<PayoutChange> findByStatusNotOrderByRequestedAtDesc(PayoutChange.Status status, Limit limit);
}
