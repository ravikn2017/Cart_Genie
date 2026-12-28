package com.cartgenie.dto;

import com.cartgenie.entity.Account;
import com.cartgenie.entity.AccountKind;
import java.util.UUID;

/**
 * An account and its balance.
 *
 * @param id account id
 * @param kind platform or customer account
 * @param code platform account code, or null for a customer account
 * @param name display name
 * @param userId owner id, or null for a platform account
 * @param balanceCents balance in cents
 */
public record AccountResponse(
        UUID id,
        AccountKind kind,
        String code,
        String name,
        UUID userId,
        long balanceCents
) {

    /**
     * Builds the response from an account.
     *
     * @param account account to convert
     * @return the response
     */
    public static AccountResponse from(Account account) {
        UUID userId = account.getUser() == null ? null : account.getUser().getId();
        return new AccountResponse(
                account.getId(),
                account.getKind(),
                account.getCode(),
                account.getName(),
                userId,
                account.getBalanceCents()
        );
    }
}
