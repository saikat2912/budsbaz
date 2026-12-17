package com.budsbaz.auth.otp;

/**
 * A way of proving a user owns a phone number. Implementations are selected by
 * {@code budsbaz.auth.otp-provider} through {@link OtpProviderRegistry}.
 *
 * <ul>
 *   <li>{@code dev} — fixed code, local development only ({@link DevOtpProvider})</li>
 *   <li>{@code firebase} — the app runs Firebase phone auth and sends us a Firebase ID token (TODO)</li>
 *   <li>{@code msg91} — the server sends and verifies the SMS code via MSG91 (TODO, launch)</li>
 * </ul>
 */
public interface OtpProvider {

    /** The value of {@code budsbaz.auth.otp-provider} that selects this provider. */
    String id();

    /** True when the server sends the code itself; false when the client SDK does (Firebase). */
    boolean serverSendsCode();

    /** Sends a code to the number. A no-op for client-driven providers. */
    void sendCode(String phoneE164);

    /**
     * Verifies the code or provider token and returns the verified number.
     *
     * @throws OtpVerificationException when verification fails
     */
    VerifiedPhone verify(OtpVerificationRequest request);
}
