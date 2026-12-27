package com.cartgenie.security;

import com.cartgenie.entity.Role;

public final class Roles {

    private Roles() {
    }

    public static boolean isStaff(Role role) {
        return role == Role.STORE_MANAGER || role == Role.ADMIN;
    }
}
