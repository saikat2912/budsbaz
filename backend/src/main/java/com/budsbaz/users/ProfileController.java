package com.budsbaz.users;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.budsbaz.platform.ApiException;
import com.budsbaz.users.ProfileService.ProfileView;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The signed-in user's own account (S-05, S-06, S-07, S-35, S-39). Never returns the phone number. */
@RestController
@RequestMapping("/api/v1/me")
class ProfileController {

    private final ProfileService profiles;

    ProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    ProfileView me(@AuthenticationPrincipal Jwt jwt) {
        return profiles.profile(userId(jwt));
    }

    @PatchMapping
    ProfileView update(@AuthenticationPrincipal Jwt jwt, @RequestBody UpdateProfileRequest request) {
        return profiles.updateProfile(userId(jwt), request.displayName(), request.accountType(), request.preferredLanguage());
    }

    @PutMapping("/location")
    ProfileView location(@AuthenticationPrincipal Jwt jwt, @RequestBody LocationRequest request) {
        UUID userId = userId(jwt);
        if (request.areaId() != null) {
            return profiles.setLocationByArea(userId, request.areaId());
        }
        if (request.latitude() == null || request.longitude() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "location.required", "Send latitude and longitude, or an areaId");
        }
        return profiles.setLocationByCoordinates(userId, request.latitude(), request.longitude());
    }

    @PutMapping("/shop")
    ProfileView shop(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ShopRequest request) {
        return profiles.upsertShop(userId(jwt), request.shopName(), request.addressText(),
                request.latitude(), request.longitude(), request.openingHours(), request.brands());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    void delete(@AuthenticationPrincipal Jwt jwt) {
        profiles.requestDeletion(userId(jwt));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    record UpdateProfileRequest(String displayName, AccountType accountType, String preferredLanguage) {
    }

    record LocationRequest(Double latitude, Double longitude, UUID areaId) {
    }

    record ShopRequest(@NotBlank @Size(max = 80) String shopName,
                       @Size(max = 300) String addressText,
                       @NotNull Double latitude,
                       @NotNull Double longitude,
                       Map<String, Object> openingHours,
                       List<String> brands) {
    }
}
