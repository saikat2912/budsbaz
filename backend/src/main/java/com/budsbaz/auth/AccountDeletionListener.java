package com.budsbaz.auth;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.budsbaz.users.AccountDeletionRequested;

/** Ends every session as soon as a user asks to delete their account (same transaction). */
@Component
class AccountDeletionListener {

    private final TokenService tokens;

    AccountDeletionListener(TokenService tokens) {
        this.tokens = tokens;
    }

    @EventListener
    void on(AccountDeletionRequested event) {
        tokens.revokeAllForUser(event.userId());
    }
}
