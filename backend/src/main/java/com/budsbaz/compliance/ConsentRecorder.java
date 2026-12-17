package com.budsbaz.compliance;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.budsbaz.platform.ApiException;

/** Records consents with the document version and language the user saw (DPDP requirement). */
@Service
public class ConsentRecorder {

    public static final Set<String> SIGN_UP_REQUIRED = Set.of("TERMS", "PRIVACY");

    private static final Set<String> KNOWN_TYPES = Set.of("TERMS", "PRIVACY", "LOCATION", "ADS");
    private static final Set<String> LANGUAGES = Set.of("en", "hi", "kn");

    private final JdbcClient jdbc;

    public ConsentRecorder(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID userId, List<Consent> consents) {
        for (Consent consent : consents) {
            if (consent == null || !KNOWN_TYPES.contains(consent.type())
                    || !LANGUAGES.contains(consent.language())
                    || consent.documentVersion() == null || consent.documentVersion().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "consent.invalid", "Unknown consent type, language or version");
            }
        }
        for (Consent consent : consents) {
            jdbc.sql("""
                            insert into consent_records (user_id, consent_type, document_version, language)
                            values (:userId, :type, :version, :language)
                            """)
                    .param("userId", userId)
                    .param("type", consent.type())
                    .param("version", consent.documentVersion())
                    .param("language", consent.language())
                    .update();
        }
    }
}
