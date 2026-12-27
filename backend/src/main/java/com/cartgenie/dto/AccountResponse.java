package com.cartgenie.dto;

import com.cartgenie.entity.Account;
import com.cartgenie.entity.AccountKind;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        AccountKind kind,
        String code,
        String name,
        UUID userId,
        long balanceCents
) {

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
