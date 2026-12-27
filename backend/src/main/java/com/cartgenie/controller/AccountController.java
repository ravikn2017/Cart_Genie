package com.cartgenie.controller;

import com.cartgenie.dto.AccountResponse;
import com.cartgenie.dto.AddFundsRequest;
import com.cartgenie.dto.LedgerEntryResponse;
import com.cartgenie.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Read the caller's balance")
    public AccountResponse me() {
        return accountService.getMine();
    }

    @GetMapping("/me/ledger")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Read the caller's ledger")
    public List<LedgerEntryResponse> myLedger() {
        return accountService.getMyLedger();
    }

    @PostMapping("/me/wallet")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Add dummy funds from the opening float to the caller's account")
    public AccountResponse addFunds(@Valid @RequestBody AddFundsRequest request) {
        return accountService.addFunds(request.amountCents());
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List platform and customer balances. Admin only")
    public List<AccountResponse> list() {
        return accountService.listAll();
    }
}
