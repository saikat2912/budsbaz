package com.budsbaz.auth.otp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Local-development provider: accepts the fixed code {@value #DEV_CODE} for any valid Indian mobile number.
 * Only registered when {@code budsbaz.auth.otp-provider=dev}, which is set in {@code application-local.yml} only.
 */
@Component
@ConditionalOnProperty(name = "budsbaz.auth.otp-provider", havingValue = "dev")
public class DevOtpProvider implements OtpProvider {

    static final String DEV_CODE = "123456";

    private static final Logger log = LoggerFactory.getLogger(DevOtpProvider.class);

    public DevOtpProvider() {
        log.warn("DevOtpProvider is active: any valid number logs in with code {}. Never use in production.", DEV_CODE);
    }

    @Override
    public String id() {
        return "dev";
    }

    @Override
    public boolean serverSendsCode() {
        return true;
    }

    @Override
    public void sendCode(String phoneE164) {
        if (!IndianPhoneNumbers.isValid(phoneE164)) {
            throw new OtpVerificationException("phone.invalid");
        }
        // Nothing is sent; the code is always DEV_CODE.
    }

    @Override
    public VerifiedPhone verify(OtpVerificationRequest request) {
        if (request == null || !IndianPhoneNumbers.isValid(request.phoneE164())) {
            throw new OtpVerificationException("phone.invalid");
        }
        if (!DEV_CODE.equals(request.code())) {
            throw new OtpVerificationException("otp.invalid");
        }
        return new VerifiedPhone(request.phoneE164());
    }
}
