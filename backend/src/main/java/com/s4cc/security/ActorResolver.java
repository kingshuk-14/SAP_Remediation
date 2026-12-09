package com.s4cc.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Resolves who is acting: explicit header first, then the signed-in session, never a blank string. */
@Component
public class ActorResolver {

    public String resolve(String headerValue, Authentication auth) {
        if (headerValue != null && !headerValue.isBlank()) return headerValue.trim();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null
                && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return "unknown";
    }
}
