package com.budsbaz.users;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account lookup and creation for the auth module. Phone numbers stay inside this module and auth. */
@Service
public class UserAccounts {

    private final JdbcClient jdbc;

    public UserAccounts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserAccount> findByPhone(String phoneE164) {
        return jdbc.sql("select id, status from users where phone_e164 = :phone")
                .param("phone", phoneE164)
                .query((rs, rowNum) -> new UserAccount(rs.getObject("id", UUID.class), rs.getString("status"), false))
                .optional();
    }

    public Optional<String> statusOf(UUID userId) {
        return jdbc.sql("select status from users where id = :id")
                .param("id", userId)
                .query((rs, rowNum) -> rs.getString("status"))
                .optional();
    }

    /** Creates an account for a verified phone number, or returns the existing one if another request won the race. */
    @Transactional
    public UserAccount create(String phoneE164) {
        Optional<UUID> id = jdbc.sql("""
                        insert into users (phone_e164) values (:phone)
                        on conflict (phone_e164) do nothing
                        returning id
                        """)
                .param("phone", phoneE164)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .optional();
        return id.map(created -> new UserAccount(created, "ACTIVE", true))
                .orElseGet(() -> findByPhone(phoneE164).orElseThrow());
    }
}
