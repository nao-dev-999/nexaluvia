package com.nexaluvia.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import com.nexaluvia.core.exception.BusinessException;

/** AP0023/AP0024 and all-session revocation. Call only after account authentication. */
public final class AuthSessionService {
    private final FindByIndexNameSessionRepository<? extends Session> sessions;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    public AuthSessionService(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = Objects.requireNonNull(sessions);
    }

    public void login(HttpServletRequest request, HttpServletResponse response, SessionPrincipal principal) {
        Objects.requireNonNull(principal);
        try {
            // A prior session is never reused. The BFF must send only the selected realm's cookie.
            RealmSessionIdResolver.selectForLogin(request, principal.realm());
            var existing = request.getSession(false);
            if (existing != null) existing.invalidate();
            var session = request.getSession(true);
            session.setMaxInactiveInterval(Math.toIntExact((principal.administrator()
                    ? Duration.ofMinutes(30) : Duration.ofDays(30)).toSeconds()));
            session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, principal.getName());
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, principal.authorities()));
            contexts.saveContext(context, request, response);
            SecurityContextHolder.setContext(context);
        } catch (DataAccessException failure) {
            SecurityContextHolder.clearContext();
            throw new BusinessException("E0008");
        }
    }

    public void logout(HttpServletRequest request) {
        try {
            var session = request.getSession(false);
            if (session == null) throw new BusinessException("E0002");
            session.invalidate();
            SecurityContextHolder.clearContext();
        } catch (DataAccessException failure) {
            throw new BusinessException("E0008");
        }
    }

    /** Call before committing a password/account/role change. Failures must abort that change. */
    public void revokeAll(SessionPrincipal.Realm realm, long id) {
        if (id <= 0 || realm == null) throw new IllegalArgumentException("Invalid principal");
        String owner = (realm == SessionPrincipal.Realm.ADMIN ? "admin:" : "member:") + id;
        try {
            sessions.findByPrincipalName(owner).keySet().forEach(sessions::deleteById);
        } catch (DataAccessException failure) {
            throw new BusinessException("E0008");
        }
    }
}
