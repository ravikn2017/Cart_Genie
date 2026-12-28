package com.cartgenie.security;

import com.cartgenie.entity.User;
import com.cartgenie.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

/** Gives services the signed-in user for the current request. */
@Component
public class CurrentUser {

    private final UserRepository userRepository;

    public CurrentUser(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Returns the caller from the security context without reading the database.
     *
     * @return the caller, with the role from the access token
     * @throws UsernameNotFoundException if no shop user is signed in. The API returns 401
     */
    public CartGenieUserDetails requireDetails() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CartGenieUserDetails details)) {
            throw new UsernameNotFoundException("No authenticated user");
        }
        return details;
    }

    /**
     * Loads the caller's row from the database.
     *
     * <p>Use {@link #requireDetails()} for role checks. The role on this entity is the stored one,
     * which may be newer than the role on the token.
     *
     * @return the caller's user entity
     * @throws UsernameNotFoundException if nobody is signed in or the user no longer exists
     */
    public User requireUser() {
        CartGenieUserDetails details = requireDetails();
        return userRepository.findById(details.getId())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
