package com.budsbaz.auth.otp;

/** Thrown when an OTP or provider token cannot be verified. Never include the code or number in the message. */
public class OtpVerificationException extends RuntimeException {

    private final String code;

    public OtpVerificationException(String code) {
        super("OTP verification failed: " + code);
        this.code = code;
    }

    /** Stable error code for the app, e.g. {@code otp.invalid}. */
    public String code() {
        return code;
    }
}
