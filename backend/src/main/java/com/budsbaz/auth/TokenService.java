package com.budsbaz.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.budsbaz.platform.ApiException;

/**
 * Access tokens (JWT, 15 minutes) and refresh tokens (random, 90 days, stored only as SHA-256
 * hashes, rotated on every use). Presenting an already-rotated refresh token revokes every token
 * on that device, because it means the token was copied.
 * Methods join the caller's transaction.
 */
@Service
class TokenService {

    static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);
    static final Duration REFRESH_TOKEN_TTL = Duration.ofDays(90);

    private final JwtEncoder encoder;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    TokenService(JwtEncoder encoder, JdbcClient jdbc, Clock clock) {
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record TokenPair(String accessToken, long accessExpiresInSeconds, String refreshToken, long refreshExpiresInSeconds) {
    }

    record StoredRefreshToken(UUID id, UUID userId, UUID deviceId) {
    }

    TokenPair issue(UUID userId, UUID deviceId) {
        return issueAndReturnId(userId, deviceId).pair();
    }

    /** Checks a presented refresh token; revokes the whole device on reuse. Throws on any problem. */
    StoredRefreshToken validateForRotation(String presented) {
        record Row(UUID id, UUID userId, UUID deviceId, OffsetDateTime expiresAt, OffsetDateTime revokedAt, UUID replacedBy) {
        }
        Row row = jdbc.sql("""
                        select id, user_id, device_id, expires_at, revoked_at, replaced_by
                        from refresh_tokens where token_hash = :hash for update
                        """)
                .param("hash", sha256(presented))
                .query((rs, rowNum) -> new Row(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getObject("device_id", UUID.class),
                        rs.getObject("expires_at", OffsetDateTime.class),
                        rs.getObject("revoked_at", OffsetDateTime.class),
                        rs.getObject("replaced_by", UUID.class)))
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "token.invalid", "Unknown refresh token"));

        if (row.revokedAt() != null) {
            if (row.replacedBy() != null) {
                revokeDevice(row.deviceId());
                throw new ApiException(HttpStatus.UNAUTHORIZED, "token.reused",
                        "This refresh token was already used; please sign in again");
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, "token.revoked", "Session has ended; please sign in again");
        }
        if (row.expiresAt().toInstant().isBefore(clock.instant())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "token.expired", "Session has expired; please sign in again");
        }
        return new StoredRefreshToken(row.id(), row.userId(), row.deviceId());
    }

    /** Issues a new pair and marks the old refresh token as replaced. */
    TokenPair rotate(StoredRefreshToken old) {
        Issued issued = issueAndReturnId(old.userId(), old.deviceId());
        jdbc.sql("""
                        update refresh_tokens set revoked_at = now(), replaced_by = :newId, updated_at = now()
                        where id = :oldId
                        """)
                .param("newId", issued.id()).param("oldId", old.id())
                .update();
        return issued.pair();
    }

    void revoke(String presented, UUID userId) {
        jdbc.sql("""
                        update refresh_tokens set revoked_at = now(), updated_at = now()
                        where token_hash = :hash and user_id = :userId and revoked_at is null
                        """)
                .param("hash", sha256(presented)).param("userId", userId)
                .update();
    }

    void revokeDevice(UUID deviceId) {
        jdbc.sql("update refresh_tokens set revoked_at = now(), updated_at = now() where device_id = :d and revoked_at is null")
                .param("d", deviceId).update();
    }

    void revokeAllForUser(UUID userId) {
        jdbc.sql("update refresh_tokens set revoked_at = now(), updated_at = now() where user_id = :u and revoked_at is null")
                .param("u", userId).update();
    }

    private record Issued(UUID id, TokenPair pair) {
    }

    private Issued issueAndReturnId(UUID userId, UUID deviceId) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("budsbaz")
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(ACCESS_TOKEN_TTL))
                .claim("did", deviceId.toString())
                .build();
        String accessToken = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        String refreshToken = newRefreshToken();
        UUID id = jdbc.sql("""
                        insert into refresh_tokens (user_id, device_id, token_hash, expires_at)
                        values (:userId, :deviceId, :hash, :expiresAt)
                        returning id
                        """)
                .param("userId", userId)
                .param("deviceId", deviceId)
                .param("hash", sha256(refreshToken))
                .param("expiresAt", OffsetDateTime.ofInstant(now.plus(REFRESH_TOKEN_TTL), ZoneOffset.UTC))
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .single();
        return new Issued(id, new TokenPair(accessToken, ACCESS_TOKEN_TTL.toSeconds(),
                refreshToken, REFRESH_TOKEN_TTL.toSeconds()));
    }

    private String newRefreshToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
