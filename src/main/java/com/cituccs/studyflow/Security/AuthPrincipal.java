package com.cituccs.studyflow.Security;

/**
 * Authenticated user identity extracted from a verified JWT and stored in Spring SecurityContext.
 */
public record AuthPrincipal(int userId, String email) {
}
