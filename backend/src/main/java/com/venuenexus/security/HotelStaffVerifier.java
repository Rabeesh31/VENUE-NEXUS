package com.venuenexus.security;

import java.util.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

@org.springframework.stereotype.Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="nexus.hotel.keycloak.enabled",havingValue="true")
public class HotelStaffVerifier {
    private final JwtDecoder decoder;
    public HotelStaffVerifier(@org.springframework.beans.factory.annotation.Qualifier("keycloakJwtDecoder") JwtDecoder decoder) {
        this.decoder=decoder;
    }
    public boolean handles(String path) {
        return path.matches("/api/v1/staff/(stays|tasks|availability|requests|sla|request-types|resource-types)(/.*)?");
    }
    private static Set<String> values(Object claim) {
        if(!(claim instanceof Collection<?> list)) throw new IllegalArgumentException("Missing scope");
        var result=new HashSet<String>();
        for(var value:list) result.add(String.valueOf(value));
        return result;
    }
    public void authenticate(String token,String path,String method) {
        var jwt=decoder.decode(token);
        if(jwt.getExpiresAt()==null || jwt.getSubject()==null || jwt.getClaim("tenant_id")==null)
            throw new IllegalArgumentException("Incomplete token");
        var user=UUID.fromString(jwt.getSubject());
        var tenant=UUID.fromString(jwt.getClaimAsString("tenant_id"));
        var roles=values(jwt.getClaim("roles"));
        roles.retainAll(Set.of("TENANT_ADMIN","VENUE_MANAGER","SUPERVISOR","STAFF"));
        if(roles.isEmpty()) throw new IllegalArgumentException("Missing staff role");
        var venues=new HashSet<UUID>();
        if(jwt.hasClaim("venue_ids")) for(var id:values(jwt.getClaim("venue_ids"))) venues.add(UUID.fromString(id));
        String permission=switch(path.split("/")[4]) {
            case "stays" -> "STAY_MANAGE";
            case "request-types","resource-types" -> "CATALOG_MANAGE";
            case "sla" -> "SLA_VIEW";
            case "requests" -> method.equals("GET") && !path.endsWith("/candidates")?"SLA_VIEW":"TASK_ASSIGN";
            default -> "TASK_WORK";
        };
        if(jwt.hasClaim("permissions") && !values(jwt.getClaim("permissions")).contains(permission))
            throw new IllegalArgumentException("Missing permission");
        ScopeContext.set(new ScopeContext.ScopePrincipal(user,tenant,venues,roles));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null,
            roles.stream().map(role->new SimpleGrantedAuthority("ROLE_"+role)).toList()));
    }
}
