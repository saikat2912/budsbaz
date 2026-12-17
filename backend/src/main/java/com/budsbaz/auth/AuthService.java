package com.budsbaz.auth;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.budsbaz.auth.TokenService.StoredRefreshToken;
import com.budsbaz.auth.TokenService.TokenPair;
import com.budsbaz.auth.otp.IndianPhoneNumbers;
import com.budsbaz.auth.otp.OtpProvider;
import com.budsbaz.auth.otp.OtpProviderRegistry;
import com.budsbaz.auth.otp.OtpVerificationException;
import com.budsbaz.auth.otp.OtpVerificationRequest;
import com.budsbaz.auth.otp.VerifiedPhone;
import com.budsbaz.compliance.Consent;
import com.budsbaz.compliance.ConsentRecorder;
import com.budsbaz.platform.ApiException;
import com.budsbaz.users.UserAccount;
import com.budsbaz.users.UserAccounts;

/** Phone sign-in: OTP request and verification, devices, token refresh and logout. */
@Service
class AuthService {

    static final int OTP_REQUESTS_PER_PHONE_PER_HOUR = 5;
    static final int OTP_REQUESTS_PER_DEVICE_PER_HOUR = 10;
    static final int OTP_VERIFICATIONS_PER_PHONE_PER_HOUR = 10;
    static final int MAX_ACCOUNTS_PER_DEVICE = 3;

    private final OtpProviderRegistry otpProviders;
    private final UserAccounts users;
    private final ConsentRecorder consents;
    private final TokenService tokens;
    private final RateLimiter limiter;
    private final JdbcClient jdbc;

    AuthService(OtpProviderRegistry otpProviders, UserAccounts users, ConsentRecorder consents,
                TokenService tokens, RateLimiter limiter, JdbcClient jdbc) {
        this.otpProviders = otpProviders;
        this.users = users;
        this.consents = consents;
        this.tokens = tokens;
        this.limiter = limiter;
        this.jdbc = jdbc;
    }

    record SignInResult(TokenPair tokens, UUID userId, boolean newUser) {
    }

    /** @return true when the server sent the code itself (the app shows the code screen either way) */
    boolean requestOtp(String phoneE164, String deviceId) {
        if (!IndianPhoneNumbers.isValid(phoneE164)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "phone.invalid", "Enter a valid Indian mobile number");
        }
        limiter.hit("otp-request:phone:" + phoneE164, OTP_REQUESTS_PER_PHONE_PER_HOUR, Duration.ofHours(1));
        limiter.hit("otp-request:device:" + deviceId, OTP_REQUESTS_PER_DEVICE_PER_HOUR, Duration.ofHours(1));
        OtpProvider provider = otpProviders.current();
        if (provider.serverSendsCode()) {
            provider.sendCode(phoneE164);
        }
        return provider.serverSendsCode();
    }

    @Transactional
    SignInResult verify(String phoneE164, String code, String providerToken, String deviceId, String platform,
                        List<Consent> givenConsents) {
        if (phoneE164 != null) {
            limiter.hit("otp-verify:phone:" + phoneE164, OTP_VERIFICATIONS_PER_PHONE_PER_HOUR, Duration.ofHours(1));
        }
        VerifiedPhone verified;
        try {
            verified = otpProviders.current().verify(new OtpVerificationRequest(phoneE164, code, providerToken));
        } catch (OtpVerificationException e) {
            HttpStatus status = "phone.invalid".equals(e.code()) ? HttpStatus.BAD_REQUEST : HttpStatus.UNAUTHORIZED;
            throw new ApiException(status, e.code(), "Verification failed");
        }

        Optional<UserAccount> existing = users.findByPhone(verified.phoneE164());
        UserAccount account;
        if (existing.isPresent()) {
            account = existing.get();
        } else {
            requireSignUpConsents(givenConsents);
            requireDeviceUnderAccountLimit(deviceId);
            account = users.create(verified.phoneE164());
        }
        if (!account.canSignIn()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account.blocked", "This account cannot sign in");
        }
        if (!givenConsents.isEmpty()) {
            consents.record(account.id(), givenConsents);
        }
        UUID devicePk = upsertDevice(account.id(), deviceId, platform);
        return new SignInResult(tokens.issue(account.id(), devicePk), account.id(), account.created());
    }

    /** Rotates the refresh token. Commits revocations even when it rejects the request. */
    @Transactional(noRollbackFor = ApiException.class)
    SignInResult refresh(String presentedRefreshToken) {
        StoredRefreshToken stored = tokens.validateForRotation(presentedRefreshToken);
        String status = users.statusOf(stored.userId()).orElse("MISSING");
        if (!"ACTIVE".equals(status)) {
            tokens.revokeAllForUser(stored.userId());
            throw new ApiException(HttpStatus.FORBIDDEN, "account.blocked", "This account cannot sign in");
        }
        jdbc.sql("update devices set last_seen_at = now(), updated_at = now() where id = :id")
                .param("id", stored.deviceId()).update();
        return new SignInResult(tokens.rotate(stored), stored.userId(), false);
    }

    @Transactional
    void logout(UUID userId, String presentedRefreshToken) {
        tokens.revoke(presentedRefreshToken, userId);
    }

    private static void requireSignUpConsents(List<Consent> given) {
        Set<String> types = given.stream().map(Consent::type).collect(Collectors.toSet());
        if (!types.containsAll(ConsentRecorder.SIGN_UP_REQUIRED)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "consent.required",
                    "Accept the terms and privacy policy to create an account");
        }
    }

    private void requireDeviceUnderAccountLimit(String deviceId) {
        Integer accounts = jdbc.sql("select count(distinct user_id) from devices where device_fingerprint = :f")
                .param("f", deviceId)
                .query((rs, rowNum) -> rs.getInt(1))
                .single();
        if (accounts >= MAX_ACCOUNTS_PER_DEVICE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "device.account_limit",
                    "Too many accounts have been created on this device");
        }
    }

    private UUID upsertDevice(UUID userId, String deviceId, String platform) {
        return jdbc.sql("""
                        insert into devices (user_id, device_fingerprint, platform, last_seen_at)
                        values (:userId, :fingerprint, :platform, now())
                        on conflict (user_id, device_fingerprint) do update
                            set last_seen_at = now(), platform = excluded.platform, updated_at = now()
                        returning id
                        """)
                .param("userId", userId)
                .param("fingerprint", deviceId)
                .param("platform", platform == null || platform.isBlank() ? "android" : platform)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .single();
    }
}
