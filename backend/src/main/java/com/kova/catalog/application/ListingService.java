package com.kova.catalog.application;

import com.kova.catalog.api.Catalog;
import com.kova.catalog.api.CatalogEvents;
import com.kova.catalog.domain.Listing;
import com.kova.catalog.domain.ListingImage;
import com.kova.catalog.domain.ListingStatus;
import com.kova.catalog.infrastructure.ListingRepository;
import com.kova.catalog.infrastructure.ListingStock;
import com.kova.shared.error.KovaException;
import com.kova.shared.id.UuidV7;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.storage.ObjectStorage;
import com.kova.shared.storage.ObjectStorage.StoredObject;
import com.kova.shared.storage.ObjectStorage.Upload;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Listings: sellers write them (drafts → live), everyone browses live ones. Photos go straight from the
 * browser to object storage with a presigned URL, then are attached here after a size/type check.
 */
@Service
public class ListingService implements Catalog {

    public static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    public static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    static final Set<ListingStatus> MINE = EnumSet.complementOf(EnumSet.of(ListingStatus.REMOVED));

    private static final Logger log = LoggerFactory.getLogger(ListingService.class);

    private final ListingRepository listings;
    private final ListingStock stock;
    private final VendorDirectory vendors;
    private final ObjectStorage storage;
    private final CategoryService categories;
    private final BannedWords bannedWords;
    private final Outbox outbox;
    private final Clock clock;

    ListingService(ListingRepository listings, ListingStock stock, VendorDirectory vendors, ObjectStorage storage,
                   CategoryService categories, BannedWords bannedWords, Outbox outbox, Clock clock) {
        this.bannedWords = bannedWords;
        this.outbox = outbox;
        this.listings = listings;
        this.categories = categories;
        this.stock = stock;
        this.vendors = vendors;
        this.storage = storage;
        this.clock = clock;
    }

    // ---- Seller -----------------------------------------------------------------------------------

    @Transactional
    public Listing create(UUID userId, Listing.Details details) {
        VendorSummary vendor = seller(userId);
        bannedWords.check(details.title(), details.description());
        return listings.save(new Listing(vendor.id(), details, clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<Listing> mine(UUID userId) {
        return listings.findByVendorIdAndStatusInOrderByCreatedAtDesc(seller(userId).id(), MINE);
    }

    @Transactional(readOnly = true)
    public Listing mine(UUID userId, UUID listingId) {
        return owned(userId, listingId);
    }

    /** {@code details} gets the listing's current category id, which it may keep even if since hidden or split. */
    @Transactional
    public Listing edit(UUID userId, UUID listingId, Function<UUID, Listing.Details> details) {
        Listing listing = owned(userId, listingId);
        Listing.Details changed = details.apply(listing.categoryId());
        bannedWords.check(changed.title(), changed.description());
        listing.edit(changed, clock.instant());
        return listing;
    }

    public CategoryService categories() {
        return categories;
    }

    @Transactional
    public Listing publish(UUID userId, UUID listingId) {
        VendorSummary vendor = seller(userId);
        if (!vendor.canSell()) {
            throw KovaException.unprocessable("KYC_REQUIRED", "Verify your identity before your listings go live.");
        }
        if (!vendor.payoutReady()) {
            throw KovaException.unprocessable("PAYOUT_ACCOUNT_REQUIRED", "Add your payout account before your listings go live.");
        }
        Listing listing = owned(userId, listingId);
        if (listing.images().isEmpty()) {
            throw KovaException.unprocessable("PHOTO_REQUIRED", "Add at least one photo.");
        }
        bannedWords.check(listing.title(), listing.description()); // a word may have been banned since
        guard(() -> listing.publish(clock.instant()));
        return listing;
    }

    @Transactional
    public Listing pause(UUID userId, UUID listingId) {
        Listing listing = owned(userId, listingId);
        guard(() -> listing.pause(clock.instant()));
        return listing;
    }

    /** Hidden for good. Orders keep their snapshot; photos stay for them. */
    @Transactional
    public void remove(UUID userId, UUID listingId) {
        owned(userId, listingId).remove(clock.instant());
    }

    /** Step 1 of adding a photo: a presigned URL the browser PUTs the file to. */
    @Transactional(readOnly = true)
    public Upload photoUpload(UUID userId, UUID listingId, String contentType, long size) {
        Listing listing = owned(userId, listingId);
        checkPhoto(contentType, size);
        if (listing.images().size() >= Listing.MAX_IMAGES) {
            throw KovaException.unprocessable("TOO_MANY_PHOTOS", "A listing can have up to " + Listing.MAX_IMAGES + " photos.");
        }
        String ext = switch (contentType) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        return storage.presignUpload(keyPrefix(listingId) + UuidV7.generate(clock) + "." + ext, contentType);
    }

    /** Step 2: attach the uploaded file, after checking what was really uploaded. */
    @Transactional
    public Listing attachPhoto(UUID userId, UUID listingId, String key) {
        Listing listing = owned(userId, listingId);
        if (!key.startsWith(keyPrefix(listingId)) || key.contains("..")) {
            throw KovaException.badRequest("BAD_PHOTO_KEY", "That upload does not belong to this listing.");
        }
        if (listing.images().stream().anyMatch(i -> i.objectKey().equals(key))) {
            return listing;
        }
        StoredObject stored = storage.head(key)
                .orElseThrow(() -> KovaException.unprocessable("PHOTO_NOT_UPLOADED", "The photo did not finish uploading. Try again."));
        try {
            checkPhoto(stored.contentType(), stored.size());
        } catch (KovaException e) {
            storage.delete(key);
            throw e;
        }
        ListingImage image = guard(() -> listing.addImage(key, stored.contentType(), stored.size(), clock.instant()));
        outbox.publish(CatalogEvents.PHOTO_ADDED, Map.of("imageId", image.id(), "objectKey", key));
        return listing;
    }

    @Transactional
    public Listing removePhoto(UUID userId, UUID listingId, UUID imageId) {
        Listing listing = owned(userId, listingId);
        ListingImage removed = guard(() -> listing.removeImage(imageId, clock.instant()));
        try {
            storage.delete(removed.objectKey());
            storage.delete(ListingImage.thumbKeyFor(removed.objectKey())); // even if not noted yet
        } catch (RuntimeException e) {
            log.warn("Could not delete photo {} from storage: {}", removed.objectKey(), e.getMessage());
        }
        return listing;
    }

    @Transactional
    public Listing makeCover(UUID userId, UUID listingId, UUID imageId) {
        Listing listing = owned(userId, listingId);
        guard(() -> listing.makeCover(imageId, clock.instant()));
        return listing;
    }

    // ---- Everyone ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<Listing> newest(@Nullable Instant afterTime, @Nullable UUID afterId, int limit) {
        return afterTime == null || afterId == null
                ? listings.newest(Limit.of(limit))
                : listings.newestAfter(afterTime, afterId, Limit.of(limit));
    }

    /** Search results in the order the search ranked them. */
    @Transactional(readOnly = true)
    public List<Listing> byIdsInOrder(List<UUID> ids) {
        Map<UUID, Listing> found = new java.util.HashMap<>();
        listings.findByIdIn(ids).forEach(l -> found.put(l.id(), l));
        return ids.stream().map(found::get).filter(java.util.Objects::nonNull).toList();
    }

    /** A listing page: live, paused or sold out for everyone; drafts only for their seller. */
    @Transactional(readOnly = true)
    public Listing view(UUID listingId, @Nullable UUID viewerUserId) {
        Listing listing = listings.findById(listingId).filter(l -> l.status() != ListingStatus.REMOVED)
                .orElseThrow(ListingService::notFound);
        if (listing.status() == ListingStatus.DRAFT) {
            boolean owner = viewerUserId != null && vendors.findByUserId(viewerUserId)
                    .map(v -> v.id().equals(listing.vendorId())).orElse(false);
            if (!owner) {
                throw notFound();
            }
        }
        return listing;
    }

    public String imageUrl(ListingImage image) {
        return storage.publicUrl(image.objectKey());
    }

    /** The small version for cards and lists; the full photo until the worker has made it. */
    public String thumbUrl(ListingImage image) {
        return storage.publicUrl(image.thumbKey() == null ? image.objectKey() : image.thumbKey());
    }

    public Optional<VendorSummary> vendor(UUID vendorId) {
        return vendors.find(vendorId);
    }

    // ---- Catalog (orders module) ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<ListingSnapshot> find(UUID listingId) {
        return listings.findById(listingId).map(this::snapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ListingSnapshot> findAll(Collection<UUID> listingIds) {
        return listings.findByIdIn(listingIds).stream().collect(Collectors.toMap(Listing::id, this::snapshot, (a, b) -> a));
    }

    private ListingSnapshot snapshot(Listing l) {
        return new ListingSnapshot(l.id(), l.vendorId(), l.title(), l.price(), l.deliveryDays(),
                l.images().isEmpty() ? null : thumbUrl(l.images().getFirst()),
                l.status() == ListingStatus.ACTIVE ? l.stock() : 0);
    }

    @Override
    public boolean reserve(UUID listingId, int quantity) {
        return stock.reserve(listingId, quantity);
    }

    @Override
    public void release(UUID listingId, int quantity) {
        stock.release(listingId, quantity);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> coverImages(Collection<UUID> listingIds) {
        return listings.findByIdIn(listingIds).stream().filter(l -> !l.images().isEmpty())
                .collect(Collectors.toMap(Listing::id, l -> thumbUrl(l.images().getFirst()), (a, b) -> a));
    }

    // ---- helpers ----------------------------------------------------------------------------------

    private VendorSummary seller(UUID userId) {
        return vendors.findByUserId(userId)
                .orElseThrow(() -> KovaException.notFound("NO_VENDOR_PROFILE", "Create your store first."));
    }

    private Listing owned(UUID userId, UUID listingId) {
        UUID vendorId = seller(userId).id();
        return listings.findById(listingId)
                .filter(l -> l.vendorId().equals(vendorId) && l.status() != ListingStatus.REMOVED)
                .orElseThrow(ListingService::notFound);
    }

    private static void checkPhoto(@Nullable String contentType, long size) {
        if (contentType == null || !IMAGE_TYPES.contains(contentType)) {
            throw KovaException.unprocessable("PHOTO_TYPE", "Photos must be JPEG, PNG or WebP.");
        }
        if (size <= 0 || size > MAX_IMAGE_BYTES) {
            throw KovaException.unprocessable("PHOTO_TOO_LARGE", "Photos can be up to 5 MB.");
        }
    }

    static String keyPrefix(UUID listingId) {
        return "listings/" + listingId + "/";
    }

    static KovaException notFound() {
        return KovaException.notFound("LISTING_NOT_FOUND", "That listing does not exist.");
    }

    /** Domain rule broken (wrong status, photo limits) → 409 with the rule's message. */
    private static <T> T guard(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw KovaException.conflict("LISTING_STATE", e.getMessage() + ".");
        }
    }

    private static void guard(Runnable action) {
        guard(() -> {
            action.run();
            return null;
        });
    }
}
