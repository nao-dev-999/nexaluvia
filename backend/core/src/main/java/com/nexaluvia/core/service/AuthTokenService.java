package com.nexaluvia.core.service;

import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.entity.AuthToken;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.repository.AuthTokenRepository;
import com.nexaluvia.core.repository.MemberRepository;
import com.nexaluvia.core.repository.AdminRepository;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Single-use confirmation/reset links. The token and account mutation share one transaction. */
public class AuthTokenService {
    public enum Purpose {
        EMAIL_CONFIRMATION("10", Duration.ofHours(24)),
        PASSWORD_RESET("20", Duration.ofMinutes(30));
        final String code;
        final Duration ttl;
        Purpose(String code, Duration ttl) { this.code = code; this.ttl = ttl; }
    }

    public record Owner(Long memberId, Long adminId) {
        public Owner {
            if ((memberId == null) == (adminId == null)
                    || memberId != null && memberId <= 0 || adminId != null && adminId <= 0)
                throw new IllegalArgumentException("Invalid auth token owner");
        }
    }

    public record IssuedToken(String rawToken, Instant expiresAt) {
        @Override public String toString() { return "IssuedToken[REDACTED]"; }

        /** Caller passes the configured HTTPS screen URL, never a request-provided host. */
        public URI link(URI screen) {
            if (screen == null || !"https".equalsIgnoreCase(screen.getScheme()) || screen.getHost() == null
                    || screen.getRawUserInfo() != null || screen.getRawQuery() != null || screen.getRawFragment() != null)
                throw new IllegalArgumentException("Invalid screen URL");
            return URI.create(screen.toASCIIString() + "#token=" + rawToken);
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();
    private final AuthTokenRepository tokens;
    private final MemberRepository members;
    private final AdminRepository admins;
    private final Clock clock;

    public AuthTokenService(AuthTokenRepository tokens, MemberRepository members, AdminRepository admins, Clock clock) {
        this.tokens = Objects.requireNonNull(tokens);
        this.members = Objects.requireNonNull(members);
        this.admins = Objects.requireNonNull(admins);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedToken issue(Owner owner, Purpose purpose, String actor) {
        requireWriteTransaction();
        Objects.requireNonNull(owner);
        Objects.requireNonNull(purpose);
        if (purpose == Purpose.EMAIL_CONFIRMATION && owner.adminId() != null) throw invalid();

        // Lock existing tokens before the account. Recheck after acquiring the owner lock
        // so issuers whose first query saw no token are serialized as well.
        unused(owner, purpose);
        lockOwner(owner, purpose);
        List<AuthToken> previous = unused(owner, purpose);
        Instant now = clock.instant();
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        String hash = hash(raw);
        return OperationAuditContext.asActor(actor, now, () -> {
            for (AuthToken token : previous) token.consume(now);
            tokens.flush();
            Instant expires = now.plus(purpose.ttl);
            tokens.saveAndFlush(new AuthToken(hash, purpose.code, owner.memberId(), owner.adminId(), expires));
            return new IssuedToken(raw, expires);
        });
    }

    @Transactional(readOnly = true)
    public Owner preview(String raw, Purpose purpose) {
        Objects.requireNonNull(purpose);
        var token = tokens.findByTokenHashAndPurposeCode(hash(raw), purpose.code).orElseThrow(AuthTokenService::invalid);
        return validOwner(token, clock.instant());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Owner consume(String raw, Purpose purpose, String actor) {
        requireWriteTransaction();
        Objects.requireNonNull(purpose);
        var token = tokens.findForUpdate(hash(raw), purpose.code).orElseThrow(AuthTokenService::invalid);
        var owner = validOwner(token, clock.instant());
        lockOwner(owner, purpose);
        Instant now = clock.instant();
        validOwner(token, now);
        return OperationAuditContext.asActor(actor, now, () -> {
            token.consume(now);
            tokens.flush();
            return owner;
        });
    }

    private Owner validOwner(AuthToken token, Instant now) {
        if (token.getUsedAt() != null || !now.isBefore(token.getExpiresAt())) throw invalid();
        return new Owner(token.getMemberId(), token.getAdminId());
    }

    private List<AuthToken> unused(Owner owner, Purpose purpose) {
        return owner.memberId() != null ? tokens.findUnusedMemberForUpdate(owner.memberId(), purpose.code)
                : tokens.findUnusedAdminForUpdate(owner.adminId(), purpose.code);
    }

    private void lockOwner(Owner owner, Purpose purpose) {
        if (owner.memberId() != null) {
            var member = members.findByIdForUpdate(owner.memberId()).orElseThrow(AuthTokenService::invalid);
            String required = purpose == Purpose.EMAIL_CONFIRMATION ? "10" : "20";
            if (!required.equals(member.getStatusCode())) throw invalid();
        } else {
            var admin = admins.findByIdForUpdate(owner.adminId()).orElseThrow(AuthTokenService::invalid);
            if (purpose != Purpose.PASSWORD_RESET || !admin.isActive()) throw invalid();
        }
    }

    private static String hash(String raw) {
        if (raw == null || !raw.matches("[A-Za-z0-9_-]{43}")) throw invalid();
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(raw);
            if (decoded.length != 32 || !raw.equals(Base64.getUrlEncoder().withoutPadding().encodeToString(decoded)))
                throw invalid();
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(decoded));
        } catch (NoSuchAlgorithmException exception) {
            throw new BusinessException("E0008");
        } finally {
            java.util.Arrays.fill(decoded, (byte) 0);
        }
    }

    private static void requireWriteTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly())
            throw new IllegalStateException("Auth token write requires an active write transaction");
    }

    private static BusinessException invalid() { return new BusinessException("E4003"); }
}
