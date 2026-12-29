package com.nexaluvia.api.security;

import java.security.Principal;
import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.nexaluvia.api.filter.LoginUserLogFilter;

/** Session identity only: no credentials, email, encrypted secret, or bearer token. */
public record SessionPrincipal(long id, Realm realm, String roleCode, long loginEpochSecond)
        implements Principal, LoginUserLogFilter.LogIdentity {
    public enum Realm { MEMBER, ADMIN }

    public SessionPrincipal {
        if (id <= 0 || realm == null || loginEpochSecond < 0) throw new IllegalArgumentException("Invalid identity");
        if (realm == Realm.MEMBER && roleCode != null
                || realm == Realm.ADMIN && !List.of("10", "20", "30", "40").contains(roleCode == null ? "" : roleCode)) {
            throw new IllegalArgumentException("Invalid role");
        }
    }

    @Override public String getName() { return (administrator() ? "admin:" : "member:") + id; }
    @Override public long logUserId() { return id; }
    @Override public boolean administrator() { return realm == Realm.ADMIN; }

    public List<SimpleGrantedAuthority> authorities() {
        String authority = realm == Realm.MEMBER ? "ROLE_MEMBER" : switch (roleCode) {
            case "10" -> "ROLE_SYSTEM_ADMIN";
            case "20" -> "ROLE_PRODUCT_MANAGER";
            case "30" -> "ROLE_ORDER_MANAGER";
            case "40" -> "ROLE_SUPPORT";
            default -> throw new IllegalStateException("Invalid administrator role");
        };
        return List.of(new SimpleGrantedAuthority(authority));
    }
}
