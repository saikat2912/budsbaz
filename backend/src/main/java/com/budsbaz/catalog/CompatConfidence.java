package com.budsbaz.catalog;

/** Mirrors the Postgres enum {@code compat_confidence}. See PRD section 16. */
public enum CompatConfidence {
    VERIFIED,
    LIKELY,
    UNVERIFIED,
    NOT_CROSS_COMPATIBLE
}
