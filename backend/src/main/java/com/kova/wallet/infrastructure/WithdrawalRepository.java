package com.kova.wallet.infrastructure;

import com.kova.wallet.domain.Withdrawal;
import com.kova.wallet.domain.WithdrawalStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface WithdrawalRepository extends JpaRepository<Withdrawal, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Withdrawal w WHERE w.id = :id")
    Optional<Withdrawal> lock(UUID id);

    Optional<Withdrawal> findByVendorIdAndIdempotencyKey(UUID vendorId, String idempotencyKey);

    List<Withdrawal> findByVendorIdOrderByCreatedAtDesc(UUID vendorId, Limit limit);

    List<Withdrawal> findByStatusOrderByCreatedAtAsc(WithdrawalStatus status, Limit limit);

    boolean existsByVendorIdAndStatusIn(UUID vendorId, List<WithdrawalStatus> statuses);

    /** Transfers with no final answer for a while (stuck-withdrawal job). */
    @Query("SELECT w.id FROM Withdrawal w WHERE (w.status = com.kova.wallet.domain.WithdrawalStatus.PROCESSING AND w.processingAt <= :before) OR (w.status = com.kova.wallet.domain.WithdrawalStatus.QUEUED AND w.updatedAt <= :before)")
    List<UUID> stuck(Instant before, Limit limit);
}
