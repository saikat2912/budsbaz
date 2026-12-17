package com.budsbaz.auth.otp;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Picks the active {@link OtpProvider} from all registered implementations using
 * {@code budsbaz.auth.otp-provider}. Switching from Firebase to MSG91 is a config change.
 */
@Component
public class OtpProviderRegistry {

    private final Map<String, OtpProvider> providers;
    private final String selectedId;

    public OtpProviderRegistry(List<OtpProvider> providers,
                               @Value("${budsbaz.auth.otp-provider:}") String selectedId) {
        this.providers = providers.stream()
                .collect(Collectors.toUnmodifiableMap(OtpProvider::id, Function.identity()));
        this.selectedId = selectedId;
    }

    /**
     * @return the configured provider
     * @throws IllegalStateException when no provider matches the configuration
     */
    public OtpProvider current() {
        OtpProvider provider = providers.get(selectedId);
        if (provider == null) {
            throw new IllegalStateException("No OtpProvider for budsbaz.auth.otp-provider='" + selectedId
                    + "'. Registered: " + providers.keySet());
        }
        return provider;
    }
}
