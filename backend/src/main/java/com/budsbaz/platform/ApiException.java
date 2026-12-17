package com.budsbaz.platform;

import org.springframework.http.HttpStatus;

/**
 * An error the API reports to the app as RFC 7807 problem details with a stable {@code code}
 * (e.g. {@code otp.invalid}) that the app translates into the user's language.
 * Never put phone numbers, codes or tokens in the message.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
