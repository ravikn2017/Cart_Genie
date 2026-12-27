package com.cartgenie.service;

import com.cartgenie.dto.ChangeRoleRequest;
import com.cartgenie.dto.UserResponse;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.UserRepository;
import com.cartgenie.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    public UserService(UserRepository userRepository, AuditService auditService, CurrentUser currentUser) {
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> list() {
        requireAdmin();
        return userRepository.findAllByOrderByEmailAsc().stream()
                .map(UserResponse::from)
                .toList();
    }

    @Transactional
    public UserResponse changeRole(UUID userId, ChangeRoleRequest request) {
        User actor = requireAdmin();
        if (actor.getId().equals(userId)) {
            throw new ForbiddenException("An admin cannot change their own role");
        }
        User target = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
        Role nextRole = request.role();
        if (nextRole == Role.AGENT) {
            throw new BadRequestException("AGENT is not a shop role");
        }
        if (target.getRole() == nextRole) {
            throw new BadRequestException("Role is unchanged");
        }
        Role previous = target.getRole();
        target.setRole(nextRole);
        userRepository.save(target);
        auditService.record(
                actor,
                actingRole(),
                AuditService.ROLE_CHANGED,
                "USER",
                target.getId(),
                previous.name() + " to " + nextRole.name()
        );
        return UserResponse.from(target);
    }

    private User requireAdmin() {
        User actor = currentUser.requireUser();
        if (actingRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
        return actor;
    }

    private Role actingRole() {
        return currentUser.requireDetails().getRole();
    }
}
