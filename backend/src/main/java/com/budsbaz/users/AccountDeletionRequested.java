package com.budsbaz.users;

import java.util.UUID;

/** Published when a user asks to delete their account; other modules revoke sessions and hide content. */
public record AccountDeletionRequested(UUID userId) {
}
