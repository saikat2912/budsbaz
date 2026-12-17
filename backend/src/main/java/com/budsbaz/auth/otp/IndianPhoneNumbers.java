package com.budsbaz.auth.otp;

import java.util.regex.Pattern;

/** Validation for Indian mobile numbers in E.164 form (+91 followed by 10 digits starting 6–9). */
public final class IndianPhoneNumbers {

    private static final Pattern INDIAN_MOBILE_E164 = Pattern.compile("^\\+91[6-9]\\d{9}$");

    private IndianPhoneNumbers() {
    }

    public static boolean isValid(String phoneE164) {
        return phoneE164 != null && INDIAN_MOBILE_E164.matcher(phoneE164).matches();
    }
}
