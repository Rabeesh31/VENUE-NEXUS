package com.venuenexus.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Maps top-level Keycloak {@code roles} JWT claim entries into {@code ROLE_*} Spring Security authorities
 * and expands the Sprint 3 {@link RolePermissionMatrix} into permission authorities (intersecting
 * with explicit {@code permissions} claim entries when provided so escalation is prevented).
 */
public class KeycloakJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<StaffRole> roles = extractRoles(jwt);
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        for (StaffRole role : roles) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        }
        Set<StaffPermission> allowedPermissions = RolePermissionMatrix.permissionsForRoles(roles);
        Set<String> explicitPermissions = extractRawPermissions(jwt);
        for (StaffPermission perm : allowedPermissions) {
            if (explicitPermissions == null || explicitPermissions.contains(perm.name())) {
                authorities.add(new SimpleGrantedAuthority(perm.name()));
            }
        }
        return new JwtAuthenticationToken(jwt, List.copyOf(authorities), jwt.getSubject());
    }

    public static List<StaffRole> extractRoles(Jwt jwt) {
        Object rawRoles = jwt.getClaim("roles");
        if (!(rawRoles instanceof Collection<?> roleCollection)) {
            return List.of();
        }
        return roleCollection.stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .map(StaffRole::fromClaim)
                .flatMap(Optional::stream)
                .distinct()
                .toList();
    }

    private static Set<String> extractRawPermissions(Jwt jwt) {
        Object rawPerms = jwt.getClaim("permissions");
        if (rawPerms == null) {
            return null;
        }
        if (!(rawPerms instanceof Collection<?> permCollection)) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (Object item : permCollection) {
            if (item != null) {
                result.add(item.toString());
            }
        }
        return Set.copyOf(result);
    }
}
