package com.budsbaz.users;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.budsbaz.geo.Area;
import com.budsbaz.geo.Areas;
import com.budsbaz.platform.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The signed-in user's own profile, location and shop details. */
@Service
class ProfileService {

    private static final Set<String> LANGUAGES = Set.of("en", "hi", "kn");
    private static final int MAX_BRANDS = 20;

    private final JdbcClient jdbc;
    private final Areas areas;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;

    ProfileService(JdbcClient jdbc, Areas areas, ObjectMapper json, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.areas = areas;
        this.json = json;
        this.events = events;
    }

    record ProfileView(UUID id, String displayName, AccountType accountType, String preferredLanguage,
                       Area area, OffsetDateTime memberSince, String status, boolean profileComplete, ShopView shop) {
    }

    record ShopView(String shopName, String addressText, Area area, Map<String, Object> openingHours,
                    List<String> brands, String verificationStatus) {
    }

    private record UserRow(UUID id, String displayName, AccountType accountType, String preferredLanguage,
                           UUID areaId, OffsetDateTime createdAt, String status) {
    }

    private record ShopRow(String shopName, String addressText, String openingHoursJson, List<String> brands,
                           String verificationStatus, Double latitude, Double longitude) {
    }

    ProfileView profile(UUID userId) {
        UserRow user = loadUser(userId);
        Area area = user.areaId() == null ? null : areas.byId(user.areaId()).orElse(null);
        ShopView shop = user.accountType() == AccountType.SHOP ? loadShop(userId).orElse(null) : null;
        boolean complete = user.displayName() != null && area != null
                && (user.accountType() != AccountType.SHOP || shop != null);
        return new ProfileView(user.id(), user.displayName(), user.accountType(), user.preferredLanguage(),
                area, user.createdAt(), user.status(), complete, shop);
    }

    @Transactional
    ProfileView updateProfile(UUID userId, String displayName, AccountType accountType, String preferredLanguage) {
        UserRow user = loadUser(userId);
        if (displayName != null) {
            String trimmed = displayName.strip();
            if (trimmed.length() < 2 || trimmed.length() > 40) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "profile.display_name_invalid", "Display name must be 2 to 40 characters");
            }
            jdbc.sql("update users set display_name = :name, updated_at = now() where id = :id")
                    .param("name", trimmed).param("id", userId).update();
        }
        if (preferredLanguage != null) {
            if (!LANGUAGES.contains(preferredLanguage)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "profile.language_invalid", "Language must be en, hi or kn");
            }
            jdbc.sql("update users set preferred_language = :lang, updated_at = now() where id = :id")
                    .param("lang", preferredLanguage).param("id", userId).update();
        }
        if (accountType != null && accountType != user.accountType()) {
            if (accountType == AccountType.INDIVIDUAL) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "account_type.downgrade_not_allowed",
                        "A shop account cannot be changed back to an individual account");
            }
            jdbc.sql("update users set account_type = cast(:type as account_type), updated_at = now() where id = :id")
                    .param("type", accountType.name()).param("id", userId).update();
        }
        return profile(userId);
    }

    @Transactional
    ProfileView setLocationByCoordinates(UUID userId, double latitude, double longitude) {
        Area area = areas.resolve(latitude, longitude).orElseThrow(ProfileService::outsideServiceArea);
        jdbc.sql("""
                        update users
                        set area_id = :areaId,
                            location = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
                            updated_at = now()
                        where id = :id
                        """)
                .param("areaId", area.id()).param("lat", latitude).param("lon", longitude).param("id", userId)
                .update();
        return profile(userId);
    }

    @Transactional
    ProfileView setLocationByArea(UUID userId, UUID areaId) {
        Area area = areas.byId(areaId).orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST, "location.unknown_area", "Unknown area"));
        // A manually picked area has no exact point; distance falls back to the area centre (geo module).
        jdbc.sql("update users set area_id = :areaId, location = null, updated_at = now() where id = :id")
                .param("areaId", area.id()).param("id", userId).update();
        return profile(userId);
    }

    @Transactional
    ProfileView upsertShop(UUID userId, String shopName, String addressText, double latitude, double longitude,
                           Map<String, Object> openingHours, List<String> brands) {
        UserRow user = loadUser(userId);
        if (user.accountType() != AccountType.SHOP) {
            throw new ApiException(HttpStatus.CONFLICT, "shop.not_a_shop_account", "Switch the account to a shop first");
        }
        areas.resolve(latitude, longitude).orElseThrow(ProfileService::outsideServiceArea);
        List<String> cleanBrands = brands == null ? List.of() : brands.stream().map(String::strip).distinct().toList();
        if (cleanBrands.size() > MAX_BRANDS
                || cleanBrands.stream().anyMatch(b -> b.isEmpty() || b.length() > 40 || b.contains(","))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "shop.brands_invalid", "Up to 20 brand names, 1 to 40 characters, no commas");
        }
        jdbc.sql("""
                        insert into shops (user_id, shop_name, address_text, location, opening_hours, brands)
                        values (:id, :name, :address, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
                                cast(:hours as jsonb), string_to_array(:brands, ','))
                        on conflict (user_id) do update set
                            shop_name = excluded.shop_name,
                            address_text = excluded.address_text,
                            location = excluded.location,
                            opening_hours = excluded.opening_hours,
                            brands = excluded.brands,
                            updated_at = now()
                        """)
                .param("id", userId)
                .param("name", shopName.strip())
                .param("address", addressText == null ? "" : addressText.strip())
                .param("lat", latitude)
                .param("lon", longitude)
                .param("hours", toJson(openingHours == null ? Map.of() : openingHours))
                .param("brands", String.join(",", cleanBrands))
                .update();
        return profile(userId);
    }

    @Transactional
    void requestDeletion(UUID userId) {
        jdbc.sql("""
                        update users set status = 'DELETION_REQUESTED', deletion_requested_at = now(), updated_at = now()
                        where id = :id and status <> 'DELETION_REQUESTED'
                        """)
                .param("id", userId).update();
        events.publishEvent(new AccountDeletionRequested(userId));
    }

    private UserRow loadUser(UUID userId) {
        return jdbc.sql("""
                        select id, display_name, account_type::text as account_type, preferred_language,
                               area_id, created_at, status
                        from users where id = :id
                        """)
                .param("id", userId)
                .query((rs, rowNum) -> new UserRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("display_name"),
                        AccountType.valueOf(rs.getString("account_type")),
                        rs.getString("preferred_language"),
                        rs.getObject("area_id", UUID.class),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("status")))
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "account.not_found", "Account not found"));
    }

    private Optional<ShopView> loadShop(UUID userId) {
        Optional<ShopRow> row = jdbc.sql("""
                        select shop_name, address_text, opening_hours::text as opening_hours,
                               array_to_string(brands, ',') as brands,
                               verification_status::text as verification_status,
                               ST_Y(location::geometry) as lat, ST_X(location::geometry) as lon
                        from shops where user_id = :id
                        """)
                .param("id", userId)
                .query((rs, rowNum) -> {
                    String joined = rs.getString("brands");
                    List<String> brandList = joined == null || joined.isEmpty() ? List.of() : List.of(joined.split(","));
                    double lat = rs.getDouble("lat");
                    Double latitude = rs.wasNull() ? null : lat;
                    double lon = rs.getDouble("lon");
                    Double longitude = rs.wasNull() ? null : lon;
                    return new ShopRow(rs.getString("shop_name"), rs.getString("address_text"),
                            rs.getString("opening_hours"), brandList, rs.getString("verification_status"),
                            latitude, longitude);
                })
                .optional();
        return row.map(shop -> new ShopView(
                shop.shopName(),
                shop.addressText(),
                shop.latitude() == null ? null : areas.resolve(shop.latitude(), shop.longitude()).orElse(null),
                fromJson(shop.openingHoursJson()),
                shop.brands(),
                shop.verificationStatus()));
    }

    private static ApiException outsideServiceArea() {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "location.outside_service_area",
                "This location is outside the area we currently serve");
    }

    private String toJson(Map<String, Object> value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "shop.opening_hours_invalid", "Opening hours could not be read");
        }
    }

    private Map<String, Object> fromJson(String value) {
        if (value == null) {
            return Map.of();
        }
        try {
            return json.readValue(value, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }
}
