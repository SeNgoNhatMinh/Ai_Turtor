package com.ragapi.administration.common;

import org.springframework.security.core.Authentication;

/** The signed-in user id (JwtAuthenticationFilter puts users.id in the principal name). */
public final class CurrentActor {

    private CurrentActor() {
    }

    public static String id(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return "unknown";
        }
        return authentication.getName();
    }

    public static boolean hasRole(Authentication authentication, String role) {
        if (authentication == null) return false;
        String wanted = "ROLE_" + role;
        return authentication.getAuthorities().stream().anyMatch(a -> wanted.equals(a.getAuthority()));
    }
}
