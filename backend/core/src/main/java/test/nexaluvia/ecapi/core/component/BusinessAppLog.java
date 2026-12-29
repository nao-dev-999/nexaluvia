package test.nexaluvia.ecapi.core.component;

import java.util.LinkedHashMap;
import java.util.Objects;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Fixed business events; never log an entire Entity, an input value, or arbitrary message text. */
public final class BusinessAppLog {
    public static final String LOGGER = "nexaluvia.app";

    public enum Event {
        ORDER_STATE("注文の状態を変更した"),
        PAYMENT_STATE("決済の状態を変更した"),
        RETURN_STATE("返品の状態を変更した"),
        MEMBER_CREATE("会員を登録した"),
        MEMBER_CHANGE("会員を変更した"),
        MEMBER_DELETE("会員を削除した"),
        PRODUCT_CREATE("商品を登録した"),
        PRODUCT_CHANGE("商品を変更した"),
        PRODUCT_DELETE("商品を削除した"),
        COUPON_CREATE("クーポンを登録した"),
        COUPON_CHANGE("クーポンを変更した"),
        COUPON_DELETE("クーポンを削除した"),
        LOGIN("ログインした"),
        LOGOUT("ログアウトした"),
        LOCK("アカウントをロックした");

        private final String message;
        Event(String message) { this.message = message; }
    }

    private BusinessAppLog() {}

    /** DB state events are emitted only after commit, never for a rolled-back mutation. */
    public static void afterCommit(Class<?> source, Event event, AuditTarget target) {
        var fields = fields(source, event, target);
        var context = IntegrationLog.Context.capture();
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Commit logging requires a transaction");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                IntegrationLog.emit(LOGGER, "app", IntegrationLog.Level.INFO, context, fields);
            }
        });
    }

    /** Non-DB session events are logged only after the caller has successfully completed the action. */
    public static void completedSessionEvent(Class<?> source, Event event, AuditTarget target) {
        if (event != Event.LOGIN && event != Event.LOGOUT) {
            throw new IllegalArgumentException("Use afterCommit for DB state changes");
        }
        IntegrationLog.emit(LOGGER, "app", IntegrationLog.Level.INFO,
                IntegrationLog.Context.capture(), fields(source, event, target));
    }

    private static LinkedHashMap<String, Object> fields(Class<?> source, Event event, AuditTarget target) {
        var fields = new LinkedHashMap<String, Object>();
        fields.put("logger", Objects.requireNonNull(source).getSimpleName());
        fields.put("message", Objects.requireNonNull(event).message);
        fields.put("code", null);
        if (target != null && target.kind() != AuditTarget.Kind.ID && target.kind() != AuditTarget.Kind.ORDER
                && target.kind() != AuditTarget.Kind.CODE) {
            throw new IllegalArgumentException("Only a business identifier is allowed");
        }
        fields.put("target", target == null ? null : target.value());
        fields.put("error", null);
        return fields;
    }
}
