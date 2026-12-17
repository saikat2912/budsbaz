package com.budsbaz.auth.otp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class OtpProvidersTest {

    private final DevOtpProvider dev = new DevOtpProvider();

    @Test
    void registryReturnsTheConfiguredProvider() {
        OtpProviderRegistry registry = new OtpProviderRegistry(List.of(dev), "dev");
        assertThat(registry.current()).isSameAs(dev);
    }

    @Test
    void registryFailsClearlyWhenNothingMatches() {
        OtpProviderRegistry registry = new OtpProviderRegistry(List.of(dev), "msg91");
        assertThatThrownBy(registry::current)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("msg91");
    }

    @Test
    void devProviderAcceptsTheFixedCode() {
        VerifiedPhone phone = dev.verify(new OtpVerificationRequest("+919876543210", DevOtpProvider.DEV_CODE, null));
        assertThat(phone.phoneE164()).isEqualTo("+919876543210");
    }

    @Test
    void devProviderRejectsWrongCode() {
        assertThatThrownBy(() -> dev.verify(new OtpVerificationRequest("+919876543210", "000000", null)))
                .isInstanceOf(OtpVerificationException.class)
                .extracting(e -> ((OtpVerificationException) e).code())
                .isEqualTo("otp.invalid");
    }

    @Test
    void indianMobileNumbersOnly() {
        assertThat(IndianPhoneNumbers.isValid("+919876543210")).isTrue();
        assertThat(IndianPhoneNumbers.isValid("+915876543210")).isFalse(); // must start 6–9
        assertThat(IndianPhoneNumbers.isValid("9876543210")).isFalse();    // E.164 required
        assertThat(IndianPhoneNumbers.isValid("+14155550123")).isFalse();
        assertThat(IndianPhoneNumbers.isValid(null)).isFalse();
    }
}
