package com.budsbaz.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.budsbaz.TestcontainersConfiguration;
import com.budsbaz.catalog.CatalogAdmin;

/** Admin sign-in (password + TOTP), enrolment, lockout, catalog editing and the audit trail. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("local")
class AdminPanelTest {

    private static final String PASSWORD = "correct-horse-battery-staple";

    @Autowired
    MockMvc mvc;

    @Autowired
    AdminUsers admins;

    @Autowired
    TotpSecretCipher cipher;

    @Autowired
    CatalogAdmin catalog;

    @Autowired
    JdbcClient jdbc;

    // --- Sign-in -------------------------------------------------------------------------

    @Test
    void bootstrapAdminIsCreatedFromLocalSettings() {
        assertThat(count("select count(*) from admin_users where username = 'admin'")).isEqualTo(1);
    }

    @Test
    void anonymousVisitorsAreSentToLogin() throws Exception {
        mvc.perform(get("/admin")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/admin/login"));
        mvc.perform(get("/admin/login")).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Admin sign-in")));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        String username = newAdmin().username();
        mvc.perform(post("/admin/login").param("username", username).param("password", "not-the-password").with(csrf()))
                .andExpect(redirectedUrl("/admin/login?error"));
    }

    @Test
    void passwordAloneDoesNotOpenThePanel() throws Exception {
        MockHttpSession session = passwordStep(newAdmin(true).username());
        mvc.perform(get("/admin").session(session)).andExpect(redirectedUrl("/admin/totp"));
        mvc.perform(get("/admin/catalog").session(session)).andExpect(redirectedUrl("/admin/totp"));
    }

    @Test
    void wrongCodeKeepsTheAdminOut() throws Exception {
        TestAdmin admin = newAdmin(true);
        MockHttpSession session = passwordStep(admin.username());
        mvc.perform(post("/admin/totp").param("code", wrongCode(admin.secret())).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/totp?error"));
        mvc.perform(get("/admin").session(session)).andExpect(redirectedUrl("/admin/totp"));
    }

    @Test
    void fiveWrongCodesEndTheSession() throws Exception {
        TestAdmin admin = newAdmin(true);
        MockHttpSession session = passwordStep(admin.username());
        for (int i = 0; i < AdminAuthController.MAX_ATTEMPTS; i++) {
            mvc.perform(post("/admin/totp").param("code", wrongCode(admin.secret())).with(csrf()).session(session))
                    .andExpect(redirectedUrl("/admin/totp?error"));
        }
        mvc.perform(post("/admin/totp").param("code", Totp.currentCode(admin.secret(), Instant.now())).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/login?locked"));
        assertThat(count("select count(*) from audit_log where action = 'ADMIN_TOTP_LOCKED_OUT' and target_id = '" + admin.id() + "'"))
                .isEqualTo(1);
    }

    @Test
    void correctCodeOpensThePanelAndSignOutCloses() throws Exception {
        TestAdmin admin = newAdmin(true);
        MockHttpSession session = signIn(admin);
        mvc.perform(get("/admin").session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Dashboard")));
        mvc.perform(get("/admin/totp").session(session)).andExpect(redirectedUrl("/admin"));
        mvc.perform(post("/admin/logout").with(csrf()).session(session)).andExpect(redirectedUrl("/admin/login?logout"));
        assertThat(count("select count(*) from audit_log where action = 'ADMIN_SIGNED_IN' and target_id = '" + admin.id() + "'"))
                .isEqualTo(1);
    }

    @Test
    void firstSignInEnrolsAnAuthenticatorApp() throws Exception {
        TestAdmin admin = newAdmin(false);
        MockHttpSession session = passwordStep(admin.username());
        mvc.perform(get("/admin/totp").session(session)).andExpect(redirectedUrl("/admin/totp/enrol"));
        mvc.perform(get("/admin/totp/enrol").session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("otpauth://totp/")));
        String pending = (String) session.getAttribute(AdminAuthController.PENDING_SECRET);
        assertThat(pending).isNotNull();

        mvc.perform(post("/admin/totp/enrol").param("code", wrongCode(pending)).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/totp/enrol?error"));
        mvc.perform(post("/admin/totp/enrol").param("code", Totp.currentCode(pending, Instant.now())).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin"));
        mvc.perform(get("/admin").session(session)).andExpect(status().isOk());

        String stored = jdbc.sql("select totp_secret_encrypted from admin_users where id = :id")
                .param("id", admin.id()).query((rs, n) -> rs.getString(1)).single();
        assertThat(stored).isNotBlank().doesNotContain(pending);
        assertThat(cipher.decrypt(stored)).isEqualTo(pending);
    }

    // --- Catalog editor ------------------------------------------------------------------

    @Test
    void catalogEditsAreSavedAndAudited() throws Exception {
        MockHttpSession session = signIn(newAdmin(true));
        UUID apple = brandId("apple");
        String familyName = "Test family " + suffix();

        mvc.perform(post("/admin/catalog/brands/{id}/families", apple).param("name", familyName).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/catalog/brands/" + apple));
        UUID familyId = jdbc.sql("select id from product_families where name = :n").param("n", familyName)
                .query((rs, n) -> rs.getObject(1, UUID.class)).single();

        MvcResult created = mvc.perform(post("/admin/catalog/families/{id}/models", familyId)
                        .param("brandId", apple.toString())
                        .param("name", "Test model")
                        .param("generation", "2nd generation")
                        .param("variant", "USB-C case")
                        .with(csrf()).session(session))
                .andExpect(redirectedUrlPattern("/admin/catalog/models/*"))
                .andReturn();
        UUID modelId = UUID.fromString(created.getResponse().getRedirectedUrl().substring("/admin/catalog/models/".length()));
        assertThat(jdbc.sql("select confidence::text from models where id = :id").param("id", modelId)
                .query((rs, n) -> rs.getString(1)).single()).isEqualTo("UNVERIFIED");

        mvc.perform(post("/admin/catalog/models/{id}", modelId)
                        .param("name", "Test model")
                        .param("generation", "2nd generation")
                        .param("variant", "USB-C case")
                        .param("confidence", "LIKELY")
                        .param("parts", "LEFT_BUD", "RIGHT_BUD", "CASE")
                        .param("stepsEn", "Put both buds in the case\n\n  Hold the setup button  ")
                        .param("stepsHi", "")
                        .param("stepsKn", "")
                        .with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/catalog/models/" + modelId));

        CatalogAdmin.ModelDetail saved = catalog.model(modelId);
        assertThat(saved.confidence().name()).isEqualTo("LIKELY");
        assertThat(saved.availableParts()).extracting(Enum::name).containsExactlyInAnyOrder("LEFT_BUD", "RIGHT_BUD", "CASE");
        assertThat(saved.pairingSteps().get("en")).containsExactly("Put both buds in the case", "Hold the setup button");
        assertThat(saved.pairingSteps()).doesNotContainKey("hi");

        String modelNumber = "TEST-" + suffix().toUpperCase(); // model numbers are stored upper-case
        mvc.perform(post("/admin/catalog/models/{id}/numbers", modelId).param("modelNumber", modelNumber).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/catalog/models/" + modelId));
        mvc.perform(post("/admin/catalog/models/{id}/numbers", modelId).param("modelNumber", modelNumber.toLowerCase()).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/catalog/models/" + modelId));
        assertThat(catalog.model(modelId).modelNumbers()).hasSize(1);

        mvc.perform(get("/admin/catalog/models/{id}", modelId).session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Hold the setup button")))
                .andExpect(content().string(Matchers.containsString(modelNumber)));
        mvc.perform(get("/admin/catalog/brands/{id}", apple).session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString(familyName)));

        assertThat(count("select count(*) from audit_log where target_id in ('" + familyId + "', '" + modelId + "')"))
                .isGreaterThanOrEqualTo(4);
    }

    @Test
    void mergingMovesModelNumbersAndLocksTheDuplicate() throws Exception {
        MockHttpSession session = signIn(newAdmin(true));
        UUID family = catalog.createFamily(brandId("samsung"), "Merge family " + suffix());
        UUID keep = catalog.createModel(family, "Keep me", null, null);
        UUID duplicate = catalog.createModel(family, "Duplicate", null, null);
        catalog.addModelNumber(duplicate, "DUP-" + suffix());

        mvc.perform(post("/admin/catalog/models/{id}/merge", duplicate).param("intoModelId", keep.toString())
                        .param("reason", "Same product entered twice").with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin/catalog/models/" + keep));

        assertThat(catalog.model(duplicate).mergedInto()).isEqualTo(keep);
        assertThat(catalog.model(keep).modelNumbers()).hasSize(1);
        mvc.perform(get("/admin/catalog/models/{id}", duplicate).session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("read-only")));
    }

    @Test
    void allPanelPagesRender() throws Exception {
        MockHttpSession session = signIn(newAdmin(true));
        mvc.perform(get("/admin").session(session)).andExpect(status().isOk());
        mvc.perform(get("/admin/catalog").session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("boAt")));
        mvc.perform(get("/admin/audit").session(session)).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("ADMIN_SIGNED_IN")));
    }

    // --- Helpers -------------------------------------------------------------------------

    record TestAdmin(UUID id, String username, String secret) {
    }

    private TestAdmin newAdmin() {
        return newAdmin(true);
    }

    private TestAdmin newAdmin(boolean withAuthenticator) {
        String username = "test-admin-" + suffix();
        UUID id = admins.create(username, PASSWORD);
        String secret = null;
        if (withAuthenticator) {
            secret = Totp.newSecret();
            admins.saveTotpSecret(id, cipher.encrypt(secret));
        }
        return new TestAdmin(id, username, secret);
    }

    private MockHttpSession passwordStep(String username) throws Exception {
        MvcResult result = mvc.perform(post("/admin/login").param("username", username).param("password", PASSWORD).with(csrf()))
                .andExpect(redirectedUrl("/admin/totp"))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private MockHttpSession signIn(TestAdmin admin) throws Exception {
        MockHttpSession session = passwordStep(admin.username());
        mvc.perform(post("/admin/totp").param("code", Totp.currentCode(admin.secret(), Instant.now())).with(csrf()).session(session))
                .andExpect(redirectedUrl("/admin"));
        return session;
    }

    /** A 6-digit code that is not valid in the current window. */
    private static String wrongCode(String secret) {
        Instant now = Instant.now();
        for (int candidate = 0; ; candidate++) {
            String code = String.format("%06d", candidate);
            if (!Totp.verify(secret, code, now)) {
                return code;
            }
        }
    }

    private UUID brandId(String slug) {
        return jdbc.sql("select id from brands where slug = :s").param("s", slug)
                .query((rs, n) -> rs.getObject(1, UUID.class)).single();
    }

    private int count(String sql) {
        return jdbc.sql(sql).query((rs, n) -> rs.getInt(1)).single();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
