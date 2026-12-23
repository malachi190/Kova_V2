package com.kova.identity.api;

import com.kova.identity.application.SavedAddresses;
import com.kova.identity.application.SavedAddresses.Details;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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

/** Saved delivery addresses. Every call answers with the whole list, so the page never guesses the default. */
@RestController
@RequestMapping("/api/v1/me/addresses")
@Tag(name = "Me", description = "The signed-in user's account.")
@SecurityRequirement(name = "bearer")
class AddressController {

    /** Same limits as the delivery address on an order. */
    record SavedAddressRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Pattern(regexp = "^\\+?[0-9 ]{10,16}$", message = "Enter a phone number.") String phone,
            @NotBlank @Size(max = 200) String address,
            @NotBlank @Size(max = 60) String city,
            @NotBlank @Size(max = 40) String state,
            boolean makeDefault) {

        Details details() {
            return new Details(name.trim(), phone.replace(" ", ""), address.trim(), city.trim(), state.trim());
        }
    }

    record SavedAddress(UUID id, String name, String phone, String address, String city, String state, boolean isDefault) {
    }

    private final SavedAddresses addresses;

    AddressController(SavedAddresses addresses) {
        this.addresses = addresses;
    }

    @GetMapping
    @Operation(summary = "Your saved delivery addresses, the default first.")
    List<SavedAddress> list() {
        return addresses.of(CurrentUser.id()).stream().map(a -> new SavedAddress(a.id(), a.details().name(),
                a.details().phone(), a.details().address(), a.details().city(), a.details().state(), a.isDefault())).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Save an address (up to 10). The first one becomes the default.")
    List<SavedAddress> add(@Valid @RequestBody SavedAddressRequest request) {
        addresses.add(CurrentUser.id(), request.details(), request.makeDefault());
        return list();
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change an address. Orders already placed keep the old one.")
    List<SavedAddress> change(@PathVariable UUID id, @Valid @RequestBody SavedAddressRequest request) {
        addresses.change(CurrentUser.id(), id, request.details());
        if (request.makeDefault()) {
            addresses.makeDefault(CurrentUser.id(), id);
        }
        return list();
    }

    @PostMapping("/{id}/default")
    @Operation(summary = "Use this address first at checkout.")
    List<SavedAddress> makeDefault(@PathVariable UUID id) {
        addresses.makeDefault(CurrentUser.id(), id);
        return list();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an address.")
    List<SavedAddress> delete(@PathVariable UUID id) {
        addresses.delete(CurrentUser.id(), id);
        return list();
    }
}
