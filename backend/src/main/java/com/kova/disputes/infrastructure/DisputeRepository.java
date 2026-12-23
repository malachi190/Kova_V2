package com.kova.disputes.infrastructure;

import com.kova.disputes.domain.Dispute;
import com.kova.disputes.domain.DisputeStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DisputeRepository extends JpaRepository<Dispute, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Dispute d WHERE d.id = :id")
    Optional<Dispute> lock(UUID id);

    Optional<Dispute> findByOrderId(UUID orderId);

    List<Dispute> findByBuyerIdOrderByCreatedAtDesc(UUID buyerId, Limit limit);

    List<Dispute> findByVendorIdOrderByCreatedAtDesc(UUID vendorId, Limit limit);

    List<Dispute> findByStatusOrderByCreatedAtAsc(DisputeStatus status, Limit limit);

    @Query("SELECT d.id FROM Dispute d WHERE d.status = com.kova.disputes.domain.DisputeStatus.AWAITING_SELLER AND d.respondBy <= :now")
    List<UUID> pastResponseDeadline(Instant now, Limit limit);

    /** Fraud signal (SYSTEM.md §13): disputes this buyer lost. */
    @Query("SELECT count(d) FROM Dispute d WHERE d.buyerId = :buyerId AND d.resolution = com.kova.disputes.domain.Dispute.Resolution.RELEASED_TO_SELLER")
    long lostByBuyer(UUID buyerId);

    @Query("SELECT count(d) FROM Dispute d WHERE d.vendorId = :vendorId AND d.resolution = com.kova.disputes.domain.Dispute.Resolution.REFUNDED_TO_BUYER")
    long lostBySeller(UUID vendorId);

    long countByBuyerIdAndResolutionAndResolvedAtGreaterThanEqual(UUID buyerId, Dispute.Resolution resolution, Instant since);

    long countByVendorIdAndResolutionAndResolvedAtGreaterThanEqual(UUID vendorId, Dispute.Resolution resolution, Instant since);
}
