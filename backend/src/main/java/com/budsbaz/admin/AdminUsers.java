package com.budsbaz.admin;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Admin accounts. There is no sign-up page: the first admin is created at startup from
 * {@code budsbaz.admin.bootstrap-username} / {@code bootstrap-password} when no admin exists yet.
 */
@Service
class AdminUsers implements UserDetailsService {

    /** Granted after the password step; the panel needs {@link #ADMIN_ROLE} from the TOTP step. */
    static final String PASSWORD_VERIFIED = "ADMIN_PASSWORD_OK";
    static final String ADMIN_ROLE = "ROLE_ADMIN";

    private static final Logger log = LoggerFactory.getLogger(AdminUsers.class);

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final String bootstrapUsername;
    private final String bootstrapPassword;

    AdminUsers(JdbcClient jdbc, PasswordEncoder passwords,
               @Value("${budsbaz.admin.bootstrap-username:}") String bootstrapUsername,
               @Value("${budsbaz.admin.bootstrap-password:}") String bootstrapPassword) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.bootstrapUsername = bootstrapUsername;
        this.bootstrapPassword = bootstrapPassword;
    }

    record AdminUser(UUID id, String username, String totpSecretEncrypted) {
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        String hash = jdbc.sql("select password_hash from admin_users where username = :u")
                .param("u", username)
                .query((rs, n) -> rs.getString("password_hash"))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Unknown admin"));
        return User.withUsername(username).password(hash).authorities(PASSWORD_VERIFIED).build();
    }

    Optional<AdminUser> byUsername(String username) {
        return jdbc.sql("select id, username, totp_secret_encrypted from admin_users where username = :u")
                .param("u", username)
                .query((rs, n) -> new AdminUser(rs.getObject("id", UUID.class), rs.getString("username"),
                        rs.getString("totp_secret_encrypted")))
                .optional();
    }

    UUID create(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.length() < 12) {
            throw new IllegalArgumentException("Admin username required and password must be at least 12 characters");
        }
        return jdbc.sql("insert into admin_users (username, password_hash) values (:u, :p) returning id")
                .param("u", username.strip())
                .param("p", passwords.encode(rawPassword))
                .query((rs, n) -> rs.getObject("id", UUID.class))
                .single();
    }

    void saveTotpSecret(UUID adminId, String encryptedSecret) {
        jdbc.sql("update admin_users set totp_secret_encrypted = :s, updated_at = now() where id = :id")
                .param("s", encryptedSecret).param("id", adminId).update();
    }

    @EventListener(ApplicationReadyEvent.class)
    void bootstrapFirstAdmin() {
        int admins = jdbc.sql("select count(*) from admin_users").query((rs, n) -> rs.getInt(1)).single();
        if (admins > 0 || bootstrapUsername.isBlank()) {
            return;
        }
        create(bootstrapUsername, bootstrapPassword);
        log.warn("Created the first admin account '{}' from bootstrap settings. Sign in and enrol an authenticator app now.",
                bootstrapUsername);
    }
}
