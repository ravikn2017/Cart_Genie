package com.cartgenie.repository;

import com.cartgenie.entity.LedgerEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Reads and inserts ledger entries. The database rejects updates and deletes. */
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    /**
     * Lists the transfers of one order.
     *
     * @param orderId order id
     * @return the payment and any refund
     */
    List<LedgerEntry> findByOrderId(UUID orderId);

    /**
     * Lists the transfers of an account. Pass the same id twice to get both directions.
     *
     * @param fromAccountId account that paid
     * @param toAccountId account that received
     * @return matching entries, in no fixed order
     */
    List<LedgerEntry> findByFromAccountIdOrToAccountId(UUID fromAccountId, UUID toAccountId);

    /**
     * Lists the transfers of an account, newest first. Pass the same id twice to get both
     * directions.
     *
     * @param fromAccountId account that paid
     * @param toAccountId account that received
     * @return matching entries
     */
    List<LedgerEntry> findByFromAccountIdOrToAccountIdOrderByCreatedAtDesc(UUID fromAccountId, UUID toAccountId);

    /**
     * Lists every transfer, newest first, and loads accounts and orders in the same query. Orders
     * use a left join because signup credit and top-ups have none.
     *
     * @return all entries
     */
    @Query("""
            select entry from LedgerEntry entry
            join fetch entry.fromAccount
            join fetch entry.toAccount
            left join fetch entry.order
            order by entry.createdAt desc
            """)
    List<LedgerEntry> findAllFetchedOrderByCreatedAtDesc();
}
