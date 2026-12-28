package com.cartgenie.repository;

import com.cartgenie.entity.Account;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves wallet and platform accounts. */
public interface AccountRepository extends JpaRepository<Account, UUID> {

    /**
     * Finds a platform account.
     *
     * @param code account code, such as {@code PLATFORM_CASH}
     * @return the account, or empty
     */
    Optional<Account> findByCode(String code);

    /**
     * Finds a user's account.
     *
     * @param userId owner id
     * @return the account, or empty
     */
    Optional<Account> findByUserId(UUID userId);

    /**
     * Lists every account, sorted by kind and then name.
     *
     * @return all accounts
     */
    List<Account> findAllByOrderByKindAscNameAsc();

    /**
     * Loads an account and locks its row until the transaction ends. Lock two accounts in id order
     * to avoid deadlocks.
     *
     * @param id account id
     * @return the locked account, or empty
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);
}
