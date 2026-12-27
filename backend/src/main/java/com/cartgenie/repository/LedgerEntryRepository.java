package com.cartgenie.repository;

import com.cartgenie.entity.LedgerEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findByOrderId(UUID orderId);

    List<LedgerEntry> findByFromAccountIdOrToAccountId(UUID fromAccountId, UUID toAccountId);

    List<LedgerEntry> findByFromAccountIdOrToAccountIdOrderByCreatedAtDesc(UUID fromAccountId, UUID toAccountId);
}
