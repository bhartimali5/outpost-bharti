package com.thub.outpost.founder.security;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.Role;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Who is calling: the "principal" Spring Security keeps for the current request. Controllers receive it with
 * {@code @AuthenticationPrincipal AuthenticatedFounder me}.
 *
 * A small immutable record rather than the Founder entity: the entity would be detached (loaded outside any
 * transaction) and its lazy fields would fail to load later.
 */
public record AuthenticatedFounder(UUID id, String email, Role role, boolean onboarded) {

    /** Built from the founder row JwtAuthFilter loads on every request, so role and onboarded are always current. */
    public static AuthenticatedFounder from(Founder founder) {
        return new AuthenticatedFounder(founder.getId(), founder.getEmail(), founder.getRole(), founder.isOnboarded());
    }

    /** Spring Security's roles are authorities with a "ROLE_" prefix: hasRole('ADMIN') checks for ROLE_ADMIN. */
    public List<GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
}
