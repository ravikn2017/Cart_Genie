package com.cartgenie.controller;

import com.cartgenie.dto.ChangeRoleRequest;
import com.cartgenie.dto.UserResponse;
import com.cartgenie.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin endpoints for listing users and changing their roles. */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /**
     * Returns every user.
     *
     * @return all users, sorted by email
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List users. Admin only")
    public List<UserResponse> list() {
        return userService.list();
    }

    /**
     * Changes another user's role.
     *
     * @param id user id
     * @param request new role
     * @return the updated user
     * @throws com.cartgenie.exception.ForbiddenException if the caller tries to change their own
     *     role
     * @throws com.cartgenie.exception.NotFoundException if the user does not exist
     * @throws com.cartgenie.exception.BadRequestException if the new role is AGENT or is unchanged
     */
    @PatchMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Change another user's role. An admin cannot change their own role")
    public UserResponse changeRole(@PathVariable UUID id, @Valid @RequestBody ChangeRoleRequest request) {
        return userService.changeRole(id, request);
    }
}
