package com.cartgenie.repository;

import com.cartgenie.entity.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves users. */
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Finds a user by email, ignoring case.
     *
     * @param email email to look up
     * @return the user, or empty
     */
    Optional<User> findByEmailIgnoreCase(String email);

    /**
     * Checks whether an email is registered, ignoring case.
     *
     * @param email email to look up
     * @return true when a user has it
     */
    boolean existsByEmailIgnoreCase(String email);

    /**
     * Lists every user, sorted by email.
     *
     * @return all users
     */
    List<User> findAllByOrderByEmailAsc();
}
