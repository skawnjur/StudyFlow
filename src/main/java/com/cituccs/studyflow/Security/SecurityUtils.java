package com.cituccs.studyflow.Security;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Helper to read the currently authenticated student's verified userId from Spring SecurityContext.
 */
public final class SecurityUtils {

    private SecurityUtils() {}

    public static AuthPrincipal requirePrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthPrincipal principal)) {
            throw new AuthenticationCredentialsNotFoundException("Authentication required");
        }
        return principal;
    }

    public static int requireCurrentUserId() {
        return requirePrincipal().userId();
    }
}
