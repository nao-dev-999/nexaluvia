package com.nexaluvia.api.service.order;

import com.nexaluvia.core.client.payment.PaymentGateway;
import com.nexaluvia.core.component.OperationAuditContext;
import com.nexaluvia.core.exception.BusinessException;
import com.nexaluvia.core.service.cart.CartOwner;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.Prepared;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.Result;
import com.nexaluvia.core.service.order.OrderConfirmationTransactions.State;
import com.nexaluvia.api.service.cart.CartCache;
import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Nontransactional AP0015 orchestration: reservation commits before any IF0001 request. */
@Service
@Profile("database")
public class OrderConfirmationApplicationService {
    private final OrderRequestValidator validator;
    private final OrderConfirmationTransactions transactions;
    private final PaymentGateway payment;
    private final CartCache cache;
    private final Clock clock;

    @Autowired
    public OrderConfirmationApplicationService(OrderRequestValidator validator, OrderConfirmationTransactions transactions,
            PaymentGateway payment, CartCache cache) {
        this(validator, transactions, payment, cache, Clock.systemUTC());
    }

    OrderConfirmationApplicationService(OrderRequestValidator validator, OrderConfirmationTransactions transactions,
            PaymentGateway payment, CartCache cache, Clock clock) {
        this.validator = validator;
        this.transactions = transactions;
        this.payment = payment;
        this.cache = cache;
        this.clock = clock;
    }

    public Result confirm(CartOwner owner, String key, OrderRequestValidator.Request request) {
        Instant now = clock.instant();
        var input = validator.validate(owner, key, request, now);
        if (owner.memberId() == null && owner.guestCartId() == null) throw new BusinessException("E1004");
        var existing = transactions.lookup(owner, input.key(), input.contactEmail());
        if (existing.isPresent()) return replay(existing.get());
        Prepared prepared;
        try {
            prepared = audited(owner, now, () -> transactions.prepare(owner, input, now));
        } catch (DataIntegrityViolationException failure) {
            // An insert race rolls back the whole reservation before repeating the idempotency lookup.
            existing = transactions.lookup(owner, input.key(), input.contactEmail());
            if (existing.isPresent()) return replay(existing.get());
            if (uniqueConstraint(failure, "uq_coupon_uses_coupon_id_member_id")) throw new BusinessException("E3001");
            if (uniqueConstraint(failure, "uq_orders_pending_cart")) throw new BusinessException("E2003");
            throw failure;
        } catch (BusinessException failure) {
            // A cart or stock/coupon state can change while awaiting another request's commit.
            existing = transactions.lookup(owner, input.key(), input.contactEmail());
            if (existing.isPresent()) return replay(existing.get());
            throw failure;
        }
        State state = prepared.state();
        if (!prepared.created()) return replay(state);
        if (state.payTotal() == 0) return complete(owner, state, null);

        // One authorization request only. Provider token is never passed into DB services.
        PaymentGateway.Result authorization = payment.authorize(state.orderNo(), state.payTotal(),
                request.paymentToken().strip(), state.orderNo() + "-auth", clock.instant());
        return switch (authorization.status()) {
            case AUTHORIZED -> complete(owner, state, authorization);
            case CHALLENGE -> challenge(owner, state, authorization);
            case DECLINED -> cancel(owner, state, "E2001", "与信失敗");
            case UNAVAILABLE -> cancel(owner, state, "E2002", "決済サービス停止");
            case UNKNOWN -> result(transactions.current(state.orderId()), null);
        };
    }

    private Result replay(State state) {
        if ("90".equals(state.statusCode())) throw new BusinessException("E2001");
        if ("10".equals(state.statusCode()) && "10".equals(state.paymentStatus())) throw new BusinessException("E2003");
        if ("10".equals(state.statusCode()) && "15".equals(state.paymentStatus())) {
            var inquiry = payment.lookupChallenge(state.transactionId());
            if (inquiry.status() == PaymentGateway.Status.CHALLENGE) return result(state, inquiry.nextActionUrl());
            State current = transactions.current(state.orderId());
            if (!"10".equals(current.statusCode())) return replay(current);
            throw new BusinessException("E2002");
        }
        return result(state, null);
    }

    private Result complete(CartOwner owner, State state, PaymentGateway.Result authorization) {
        Instant now = clock.instant();
        State updated = audited(owner, now, () -> transactions.complete(state.orderId(), authorization, owner.actor(), now));
        if ("20".equals(updated.statusCode()) || "15".equals(updated.statusCode())) cache.invalidate(owner);
        return result(updated, null);
    }

    private Result challenge(CartOwner owner, State state, PaymentGateway.Result authorization) {
        Instant now = clock.instant();
        State updated = audited(owner, now, () -> transactions.challenge(state.orderId(), authorization, owner.actor(), now));
        return result(updated, "10".equals(updated.statusCode()) ? authorization.nextActionUrl() : null);
    }

    private Result cancel(CartOwner owner, State state, String code, String reason) {
        Instant now = clock.instant();
        State updated = audited(owner, now, () -> transactions.cancel(state.orderId(), reason, owner.actor(), now));
        if ("90".equals(updated.statusCode())) {
            com.nexaluvia.api.config.StructuredApiLog.orderConfirmation(updated.orderNo(), updated.statusCode());
            throw new BusinessException(code);
        }
        return result(updated, null);
    }

    private static boolean uniqueConstraint(Throwable failure, String name) {
        for (Throwable next = failure; next != null; next = next.getCause()) {
            if (next instanceof org.hibernate.exception.ConstraintViolationException violation
                    && name.equals(violation.getConstraintName())) return true;
            if (next instanceof java.sql.SQLException sql && "23505".equals(sql.getSQLState())
                    && sql.getMessage() != null && sql.getMessage().contains("\"" + name + "\"")) return true;
        }
        return false;
    }

    private static <T> T audited(CartOwner owner, Instant now, Supplier<T> work) {
        return OperationAuditContext.asActor(owner.actor(), now, work);
    }

    private static Result result(State state, String url) {
        if ("90".equals(state.statusCode())) throw new BusinessException("E2001");
        return new Result(state.orderNo(), state.statusCode(), state.payTotal(), url);
    }
}
