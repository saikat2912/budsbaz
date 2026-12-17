package com.budsbaz.catalog;

import java.util.UUID;

/**
 * Published when an admin merges a duplicate model into another. Listings and wanted requests
 * (later milestones) listen and move their references to {@code intoModelId}.
 */
public record ModelsMerged(UUID fromModelId, UUID intoModelId) {
}
