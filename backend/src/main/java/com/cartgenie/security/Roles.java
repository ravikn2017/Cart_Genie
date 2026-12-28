package com.cartgenie.security;

import com.cartgenie.entity.Role;

/** Role checks shared by the services. */
public final class Roles {

    private Roles() {
    }

    /**
     * Tells whether a role is shop staff.
     *
     * @param role role to check
     * @return true for a store manager or an admin
     */
    public static boolean isStaff(Role role) {
        return role == Role.STORE_MANAGER || role == Role.ADMIN;
    }
}
