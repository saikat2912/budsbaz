package com.budsbaz.auth.otp;

/**
 * Input to {@link OtpProvider#verify}.
 *
 * @param phoneE164     the number in E.164 form, e.g. +919876543210 (server-sent providers)
 * @param code          the code the user typed (server-sent providers)
 * @param providerToken a token from a client SDK, e.g. a Firebase ID token (client-driven providers)
 */
public record OtpVerificationRequest(String phoneE164, String code, String providerToken) {
}
