package com.budsbaz.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class TotpTest {

    /** RFC 6238 appendix B: SHA-1 key "12345678901234567890", 8-digit codes. */
    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void matchesRfc6238TestVectors() {
        assertThat(Totp.code(RFC_KEY, 59L / 30, 8)).isEqualTo("94287082");
        assertThat(Totp.code(RFC_KEY, 1111111109L / 30, 8)).isEqualTo("07081804");
        assertThat(Totp.code(RFC_KEY, 1111111111L / 30, 8)).isEqualTo("14050471");
        assertThat(Totp.code(RFC_KEY, 1234567890L / 30, 8)).isEqualTo("89005924");
        assertThat(Totp.code(RFC_KEY, 2000000000L / 30, 8)).isEqualTo("69279037");
    }

    @Test
    void base32MatchesRfc4648AndRoundTrips() {
        assertThat(Totp.base32Encode(RFC_KEY)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(Totp.base32Decode("GEZD GNBV gy3tqojqGEZDGNBVGY3TQOJQ")).isEqualTo(RFC_KEY);
        String secret = Totp.newSecret();
        assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
        assertThat(Totp.base32Encode(Totp.base32Decode(secret))).isEqualTo(secret);
        assertThatThrownBy(() -> Totp.base32Decode("ABC1")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsCurrentAndNeighbouringStepsOnly() {
        String secret = Totp.base32Encode(RFC_KEY);
        Instant now = Instant.ofEpochSecond(1_234_567_890L);
        String current = Totp.currentCode(secret, now);
        assertThat(Totp.verify(secret, current, now)).isTrue();
        assertThat(Totp.verify(secret, current, now.plusSeconds(30))).isTrue();
        assertThat(Totp.verify(secret, current, now.minusSeconds(30))).isTrue();
        assertThat(Totp.verify(secret, current, now.plusSeconds(90))).isFalse();
        assertThat(Totp.verify(secret, current.substring(0, 3) + " " + current.substring(3), now)).isTrue();
        assertThat(Totp.verify(secret, "12345", now)).isFalse();
        assertThat(Totp.verify(secret, null, now)).isFalse();
    }

    @Test
    void otpauthUriCarriesIssuerAndSecret() {
        String uri = Totp.otpauthUri("budsbaz admin", "admin", "ABCDEFGH");
        assertThat(uri).startsWith("otpauth://totp/budsbaz%20admin%3Aadmin?secret=ABCDEFGH&issuer=budsbaz%20admin");
    }

    @Test
    void cipherRoundTripsAndRejectsShortKeys() {
        TotpSecretCipher cipher = new TotpSecretCipher("a-test-key-that-is-long-enough-0123456789");
        String encrypted = cipher.encrypt("GEZDGNBVGY3TQOJQ");
        assertThat(encrypted).doesNotContain("GEZDGNBV");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("GEZDGNBVGY3TQOJQ");
        assertThat(cipher.encrypt("same")).isNotEqualTo(cipher.encrypt("same"));
        assertThatThrownBy(() -> new TotpSecretCipher("too-short")).isInstanceOf(IllegalStateException.class);
    }
}
