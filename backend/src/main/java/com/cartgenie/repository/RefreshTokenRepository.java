package com.cartgenie.repository;

import com.cartgenie.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves refresh tokens by hash. */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /**
     * Finds a token without locking it.
     *
     * @param tokenHash SHA-256 hash of the token
     * @return the token row, or empty
     */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Finds a token and locks its row, so two requests cannot use the same token.
     *
     * @param tokenHash SHA-256 hash of the token
     * @return the locked token row, or empty
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    /**
     * Deletes every refresh token of a user.
     *
     * @param userId user id
     */
    void deleteByUserId(UUID userId);
}
