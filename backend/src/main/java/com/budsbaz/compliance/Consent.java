package com.budsbaz.compliance;

/**
 * Something the user agreed to, in the version and language they saw.
 *
 * @param type            TERMS, PRIVACY, LOCATION or ADS
 * @param documentVersion version label of the document shown, e.g. 2027-01
 * @param language        en, hi or kn
 */
public record Consent(String type, String documentVersion, String language) {
}
