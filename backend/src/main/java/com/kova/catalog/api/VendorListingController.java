package com.kova.catalog.api;

import com.kova.catalog.api.ListingDtos.AttachPhotoRequest;
import com.kova.catalog.api.ListingDtos.ListingDetail;
import com.kova.catalog.api.ListingDtos.ListingRequest;
import com.kova.catalog.api.ListingDtos.PhotoUploadRequest;
import com.kova.catalog.api.ListingDtos.PhotoUploadResponse;
import com.kova.catalog.application.ListingService;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.storage.ObjectStorage.Upload;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The seller's own listings. New listings start as drafts; publishing needs a verified store, a payout
 * account and at least one photo. Photos: ask for an upload URL, PUT the file there, then attach the key.
 */
@RestController
@RequestMapping("/api/v1/vendor/listings")
@SecurityRequirement(name = "bearer")
@Tag(name = "Seller listings", description = "Create and manage your listings.")
class VendorListingController {

    private final ListingService listings;

    VendorListingController(ListingService listings) {
        this.listings = listings;
    }

    @GetMapping
    @Operation(summary = "All your listings (not removed), newest first.")
    List<ListingDetail> mine() {
        return listings.mine(CurrentUser.id()).stream().map(l -> ListingDtos.detail(l, listings)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a draft listing.")
    ListingDetail create(@Valid @RequestBody ListingRequest request) {
        return ListingDtos.detail(listings.create(CurrentUser.id(), request.details(listings.categories().forListing(request.category(), null))), listings);
    }

    @GetMapping("/{id}")
    ListingDetail get(@PathVariable UUID id) {
        return ListingDtos.detail(listings.mine(CurrentUser.id(), id), listings);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit. Orders already placed keep the old price and title.")
    ListingDetail edit(@PathVariable UUID id, @Valid @RequestBody ListingRequest request) {
        return ListingDtos.detail(listings.edit(CurrentUser.id(), id,
                current -> request.details(listings.categories().forListing(request.category(), current))), listings);
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "Go live (from draft or paused).")
    ListingDetail publish(@PathVariable UUID id) {
        return ListingDtos.detail(listings.publish(CurrentUser.id(), id), listings);
    }

    @PostMapping("/{id}/pause")
    @Operation(summary = "Hide from buyers for now.")
    ListingDetail pause(@PathVariable UUID id) {
        return ListingDtos.detail(listings.pause(CurrentUser.id(), id), listings);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove for good. Existing orders are not affected.")
    void remove(@PathVariable UUID id) {
        listings.remove(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/photos/uploads")
    @Operation(summary = "Get a URL to PUT one photo to (JPEG, PNG or WebP, up to 5 MB). Send the same Content-Type.")
    PhotoUploadResponse photoUpload(@PathVariable UUID id, @Valid @RequestBody PhotoUploadRequest request) {
        Upload upload = listings.photoUpload(CurrentUser.id(), id, request.contentType(), request.size());
        return new PhotoUploadResponse(upload.key(), upload.url(), upload.contentType(), upload.expiresIn().toSeconds());
    }

    @PostMapping("/{id}/photos")
    @Operation(summary = "Attach an uploaded photo. The first photo is the cover.")
    ListingDetail attachPhoto(@PathVariable UUID id, @Valid @RequestBody AttachPhotoRequest request) {
        return ListingDtos.detail(listings.attachPhoto(CurrentUser.id(), id, request.key()), listings);
    }

    @PostMapping("/{id}/photos/{photoId}/cover")
    @Operation(summary = "Make this photo the cover.")
    ListingDetail makeCover(@PathVariable UUID id, @PathVariable UUID photoId) {
        return ListingDtos.detail(listings.makeCover(CurrentUser.id(), id, photoId), listings);
    }

    @DeleteMapping("/{id}/photos/{photoId}")
    ListingDetail removePhoto(@PathVariable UUID id, @PathVariable UUID photoId) {
        return ListingDtos.detail(listings.removePhoto(CurrentUser.id(), id, photoId), listings);
    }
}
