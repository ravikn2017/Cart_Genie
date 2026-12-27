package com.cartgenie.security;

import com.cartgenie.entity.User;
import com.cartgenie.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {

    private final UserRepository userRepository;

    public CurrentUser(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public CartGenieUserDetails requireDetails() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CartGenieUserDetails details)) {
            throw new UsernameNotFoundException("No authenticated user");
        }
        return details;
    }

    public User requireUser() {
        CartGenieUserDetails details = requireDetails();
        return userRepository.findById(details.getId())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
