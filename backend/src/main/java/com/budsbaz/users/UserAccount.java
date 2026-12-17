package com.budsbaz.users;

import java.util.UUID;

/**
 * The minimum the auth module needs to know about an account.
 *
 * @param created true when this call created the account
 */
public record UserAccount(UUID id, String status, boolean created) {

    public boolean canSignIn() {
        return "ACTIVE".equals(status);
    }
}
