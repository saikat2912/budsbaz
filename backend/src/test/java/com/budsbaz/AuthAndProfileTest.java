package com.budsbaz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** End-to-end sign-in, token rotation, profile, location, shop and deletion flows against real PostGIS. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("local")
class AuthAndProfileTest {

    private static final String DEV_CODE = "123456";
    private static final int PHONE_BASE = ThreadLocalRandom.current().nextInt(10_000_000, 80_000_000);
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static final List<Map<String, String>> SIGN_UP_CONSENTS = List.of(
            Map.of("type", "TERMS", "documentVersion", "2027-01", "language", "en"),
            Map.of("type", "PRIVACY", "documentVersion", "2027-01", "language", "en"));

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    // --- Sign-in -------------------------------------------------------------------------

    @Test
    void newUserSignsInAndSeesTheirProfileWithoutPhoneNumber() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        assertThat(tokens.get("newUser").asBoolean()).isTrue();
        assertThat(tokens.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(tokens.get("expiresIn").asLong()).isEqualTo(900);

        perform(get("/api/v1/me"), bearer(tokens))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountType").value("INDIVIDUAL"))
                .andExpect(jsonPath("$.preferredLanguage").value("en"))
                .andExpect(jsonPath("$.profileComplete").value(false))
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.phoneE164").doesNotExist());
    }

    @Test
    void returningUserIsNotNew() throws Exception {
        String phone = newPhone();
        String device = newDevice();
        signIn(phone, device);
        JsonNode second = signIn(phone, device);
        assertThat(second.get("newUser").asBoolean()).isFalse();
    }

    @Test
    void wrongCodeIsRejected() throws Exception {
        String phone = newPhone();
        requestOtp(phone, newDevice()).andExpect(status().isAccepted());
        perform(post("/api/v1/auth/otp/verify"), null,
                Map.of("phone", phone, "code", "000000", "deviceId", newDevice(), "consents", SIGN_UP_CONSENTS))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("otp.invalid"));
    }

    @Test
    void signUpRequiresTermsAndPrivacyConsent() throws Exception {
        perform(post("/api/v1/auth/otp/verify"), null,
                Map.of("phone", newPhone(), "code", DEV_CODE, "deviceId", newDevice()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("consent.required"));
    }

    @Test
    void invalidPhoneNumberIsRejected() throws Exception {
        requestOtp("+915555555555", newDevice())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("phone.invalid"));
    }

    @Test
    void missingDeviceIdFailsValidation() throws Exception {
        perform(post("/api/v1/auth/otp/request"), null, Map.of("phone", newPhone()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation.failed"))
                .andExpect(jsonPath("$.fields.deviceId").exists());
    }

    @Test
    void otpRequestsAreLimitedToFivePerNumberPerHour() throws Exception {
        String phone = newPhone();
        String device = newDevice();
        for (int i = 0; i < 5; i++) {
            requestOtp(phone, device).andExpect(status().isAccepted());
        }
        requestOtp(phone, device)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate_limited"));
    }

    @Test
    void deviceCannotCreateMoreThanThreeAccounts() throws Exception {
        String device = newDevice();
        signIn(newPhone(), device);
        signIn(newPhone(), device);
        signIn(newPhone(), device);
        perform(post("/api/v1/auth/otp/verify"), null, verifyBody(newPhone(), device))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("device.account_limit"));
    }

    // --- Tokens --------------------------------------------------------------------------

    @Test
    void refreshRotatesAndReuseRevokesTheDevice() throws Exception {
        JsonNode first = signIn(newPhone(), newDevice());
        String r1 = first.get("refreshToken").asText();

        JsonNode second = refresh(r1).andExpect(status().isOk()).andReturn().getResponse().getContentAsString().transform(this::read);
        String r2 = second.get("refreshToken").asText();
        assertThat(r2).isNotEqualTo(r1);

        refresh(r1).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("token.reused"));
        refresh(r2).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("token.revoked"));
    }

    @Test
    void unknownRefreshTokenIsRejected() throws Exception {
        refresh("not-a-real-token").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("token.invalid"));
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        String refreshToken = tokens.get("refreshToken").asText();
        perform(post("/api/v1/auth/logout"), bearer(tokens), Map.of("refreshToken", refreshToken))
                .andExpect(status().isNoContent());
        refresh(refreshToken).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("token.revoked"));
    }

    @Test
    void profileRequiresAToken() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }

    // --- Profile and location ------------------------------------------------------------

    @Test
    void profileUpdatesAndLocationResolveToAnArea() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());

        perform(patch("/api/v1/me"), bearer(tokens), Map.of("displayName", "  Ananya ", "preferredLanguage", "kn"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Ananya"))
                .andExpect(jsonPath("$.preferredLanguage").value("kn"));

        perform(put("/api/v1/me/location"), bearer(tokens), Map.of("latitude", 12.9352, "longitude", 77.6245))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.area.name").value("Koramangala"))
                .andExpect(jsonPath("$.profileComplete").value(true))
                .andExpect(jsonPath("$.latitude").doesNotExist());

        perform(put("/api/v1/me/location"), bearer(tokens), Map.of("latitude", 28.6139, "longitude", 77.2090))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("location.outside_service_area"));
    }

    @Test
    void invalidProfileValuesAreRejected() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        perform(patch("/api/v1/me"), bearer(tokens), Map.of("preferredLanguage", "fr"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("profile.language_invalid"));
        perform(patch("/api/v1/me"), bearer(tokens), Map.of("displayName", "A"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("profile.display_name_invalid"));
    }

    @Test
    void locationCanBePickedFromTheAreaList() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        JsonNode areas = read(mvc.perform(get("/api/v1/areas")).andReturn().getResponse().getContentAsString());
        String hsrId = null;
        for (JsonNode area : areas) {
            if ("HSR Layout".equals(area.get("name").asText())) {
                hsrId = area.get("id").asText();
            }
        }
        assertThat(hsrId).isNotNull();
        perform(put("/api/v1/me/location"), bearer(tokens), Map.of("areaId", hsrId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.area.name").value("HSR Layout"));
    }

    // --- Shops ---------------------------------------------------------------------------

    @Test
    void shopOwnerSavesShopDetailsAndCannotDowngrade() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        perform(patch("/api/v1/me"), bearer(tokens), Map.of("accountType", "SHOP", "displayName", "Murugan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountType").value("SHOP"));

        Map<String, Object> shop = Map.of(
                "shopName", "Murugan Repairs",
                "addressText", "Lane off SP Road",
                "latitude", 12.9655,
                "longitude", 77.5790,
                "openingHours", Map.of("mon-sat", "10:00-20:00"),
                "brands", List.of("Apple", "Samsung", "boAt"));
        perform(put("/api/v1/me/shop"), bearer(tokens), shop)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shop.shopName").value("Murugan Repairs"))
                .andExpect(jsonPath("$.shop.verificationStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.shop.area.name").value("SP Road"))
                .andExpect(jsonPath("$.shop.brands.length()").value(3))
                .andExpect(jsonPath("$.shop.openingHours['mon-sat']").value("10:00-20:00"));

        perform(patch("/api/v1/me"), bearer(tokens), Map.of("accountType", "INDIVIDUAL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("account_type.downgrade_not_allowed"));
    }

    @Test
    void individualCannotSaveShopDetails() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        perform(put("/api/v1/me/shop"), bearer(tokens),
                Map.of("shopName", "Not a shop", "latitude", 12.9655, "longitude", 77.5790))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("shop.not_a_shop_account"));
    }

    // --- Deletion ------------------------------------------------------------------------

    @Test
    void deletionRequestEndsAllSessions() throws Exception {
        JsonNode tokens = signIn(newPhone(), newDevice());
        perform(delete("/api/v1/me"), bearer(tokens)).andExpect(status().isAccepted());
        refresh(tokens.get("refreshToken").asText())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("token.revoked"));
    }

    // --- Areas ---------------------------------------------------------------------------

    @Test
    void areasArePublicAndResolveCoordinates() throws Exception {
        mvc.perform(get("/api/v1/areas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10));
        mvc.perform(get("/api/v1/areas/resolve").param("latitude", "12.9116").param("longitude", "77.6474"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inServiceArea").value(true))
                .andExpect(jsonPath("$.area.name").value("HSR Layout"));
        mvc.perform(get("/api/v1/areas/resolve").param("latitude", "28.6139").param("longitude", "77.2090"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inServiceArea").value(false));
        mvc.perform(get("/api/v1/areas/resolve").param("latitude", "120").param("longitude", "77"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("location.invalid"));
    }

    // --- Helpers -------------------------------------------------------------------------

    private static String newPhone() {
        return "+9198" + (PHONE_BASE + SEQUENCE.incrementAndGet());
    }

    private static String newDevice() {
        return UUID.randomUUID().toString();
    }

    private static Map<String, Object> verifyBody(String phone, String device) {
        return Map.of("phone", phone, "code", DEV_CODE, "deviceId", device, "platform", "android",
                "consents", SIGN_UP_CONSENTS);
    }

    private JsonNode signIn(String phone, String device) throws Exception {
        requestOtp(phone, device).andExpect(status().isAccepted());
        String body = perform(post("/api/v1/auth/otp/verify"), null, verifyBody(phone, device))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return read(body);
    }

    private ResultActions requestOtp(String phone, String device) throws Exception {
        return perform(post("/api/v1/auth/otp/request"), null, Map.of("phone", phone, "deviceId", device));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return perform(post("/api/v1/auth/token/refresh"), null, Map.of("refreshToken", refreshToken));
    }

    private static String bearer(JsonNode tokens) {
        return "Bearer " + tokens.get("accessToken").asText();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String authorization) throws Exception {
        return perform(request, authorization, null);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String authorization, Object body) throws Exception {
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
