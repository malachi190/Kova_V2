package com.kova.catalog.infrastructure;

import com.kova.catalog.domain.Listing;
import com.kova.catalog.domain.ListingStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ListingRepository extends JpaRepository<Listing, UUID> {

    /** Newest live listings: the first page. */
    @Query("""
            SELECT l FROM Listing l
            WHERE l.status IN (com.kova.catalog.domain.ListingStatus.ACTIVE, com.kova.catalog.domain.ListingStatus.SOLD_OUT)
            ORDER BY l.publishedAt DESC, l.id DESC
            """)
    List<Listing> newest(Limit limit);

    /** Newest live listings after a cursor, keyset-paged on (published_at, id). */
    @Query("""
            SELECT l FROM Listing l
            WHERE l.status IN (com.kova.catalog.domain.ListingStatus.ACTIVE, com.kova.catalog.domain.ListingStatus.SOLD_OUT)
              AND (l.publishedAt < :afterTime OR (l.publishedAt = :afterTime AND l.id < :afterId))
            ORDER BY l.publishedAt DESC, l.id DESC
            """)
    List<Listing> newestAfter(Instant afterTime, UUID afterId, Limit limit);

    List<Listing> findByVendorIdAndStatusInOrderByCreatedAtDesc(UUID vendorId, Collection<ListingStatus> statuses);

    List<Listing> findByTakenDownAtIsNotNullOrderByTakenDownAtDesc(Limit limit);

    List<Listing> findByIdIn(Collection<UUID> ids);

    /** Takes a suspended seller's listings off sale. They stay paused after reinstatement, for the seller to check. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            UPDATE Listing l SET l.status = com.kova.catalog.domain.ListingStatus.PAUSED, l.updatedAt = :now, l.version = l.version + 1
            WHERE l.vendorId = :vendorId
              AND l.status IN (com.kova.catalog.domain.ListingStatus.ACTIVE, com.kova.catalog.domain.ListingStatus.SOLD_OUT)
            """)
    int pauseAll(UUID vendorId, Instant now);
}
