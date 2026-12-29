package test.nexaluvia.ecapi.core.service;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.Objects;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import test.nexaluvia.ecapi.core.component.AuditTarget;
import test.nexaluvia.ecapi.core.component.AuditTarget.Kind;
import test.nexaluvia.ecapi.core.component.OperationAuditContext;
import test.nexaluvia.ecapi.core.entity.OperationLog;
import test.nexaluvia.ecapi.core.repository.OperationLogRepository;

/** Audit persistence must succeed; unlike operational JSON logging, do not suppress errors. */
public class OperationAuditService {
    public enum Operation {
        LOGIN("AP0023", "ログイン", Kind.ID, true),
        PASSWORD_SET("AP0027", "パスワードの設定", Kind.ID, false),
        PRODUCT_CHANGE("AP0040", "商品変更", Kind.ID, false),
        PRODUCT_IMPORT("AP0041", "商品CSV取込", Kind.ID, false),
        CATEGORY_CREATE("AP0042", "カテゴリ登録", Kind.ID, false),
        CATEGORY_CHANGE("AP0043", "カテゴリ変更", Kind.ID, false),
        INVENTORY_ADJUST("AP0045", "在庫調整", Kind.CODE, false),
        PRICE_CHANGE("AP0047", "価格変更", Kind.CODE, false),
        ORDER_DETAIL("AP0049", "注文詳細取得", Kind.ORDER, true),
        ORDER_STATE("AP0050", "注文状態変更", Kind.ORDER, false),
        ORDER_CANCEL("AP0051", "注文キャンセル", Kind.ORDER, false),
        RETURN_INSPECT("AP0052", "返品の検品", Kind.ID, false),
        REFUND_APPROVE("AP0052", "返金の承認", Kind.ID, false),
        REFUND_REJECT("AP0052", "返金の差し戻し", Kind.ID, false),
        RETURN_WITHDRAW("AP0052", "返品の取り下げ", Kind.ID, false),
        RETURN_TRACKING("AP0052", "送り状番号の登録", Kind.ID, false),
        MEMBER_SEARCH("AP0053", "会員一覧取得", Kind.MEMBER_SEARCH, true),
        MEMBER_DETAIL("AP0054", "会員詳細取得", Kind.ID, true),
        COUPON_CHANGE("AP0056", "クーポン登録・変更", Kind.CODE, false),
        ADMIN_CHANGE("AP0060", "管理者登録・変更", Kind.ADMIN_CHANGE, false),
        PRICE_IMPORT("AP0062", "セール価格CSV取込", Kind.ID, false),
        ORDER_HOLD("AP0063", "注文の保留", Kind.ORDER, false),
        SHIPPING_ADDRESS_CHANGE("AP0066", "配送先の変更", Kind.ORDER, false),
        RETURN_CREATE("AP0068", "返品登録", Kind.ID, false);

        private final String apiId;
        private final String label;
        private final Kind kind;
        private final boolean standalone;

        Operation(String apiId, String label, Kind kind, boolean standalone) {
            this.apiId = apiId;
            this.label = label;
            this.kind = kind;
            this.standalone = standalone;
        }

        public String apiId() { return apiId; }
    }

    private final OperationLogRepository repository;

    public OperationAuditService(OperationLogRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    /** Mutation APIs call this before commit. An insertion failure propagates and rolls back the mutation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMutation(long adminId, Operation operation, AuditTarget target,
            String clientIp, Instant operatedAt) {
        if (Objects.requireNonNull(operation).standalone) {
            throw new IllegalArgumentException("Not a mutation audit operation");
        }
        persist(adminId, operation, target, clientIp, operatedAt);
    }

    /** Login and private-data reads must commit the audit before returning their response. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordStandalone(long adminId, Operation operation, AuditTarget target,
            String clientIp, Instant operatedAt) {
        if (!Objects.requireNonNull(operation).standalone) {
            throw new IllegalArgumentException("Mutation audit must share the business transaction");
        }
        persist(adminId, operation, target, clientIp, operatedAt);
    }

    private void persist(long adminId, Operation operation, AuditTarget target,
            String clientIp, Instant operatedAt) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Audit requires a write transaction");
        }
        if (adminId <= 0 || Objects.requireNonNull(target).kind() != operation.kind) {
            throw new IllegalArgumentException("Invalid audit identity or target");
        }
        if ((operation == Operation.LOGIN || operation == Operation.PASSWORD_SET)
                && !target.value().equals(Long.toString(adminId))) {
            throw new IllegalArgumentException("Authentication audit target must be the authenticated administrator");
        }
        if (!validIp(clientIp)) throw new IllegalArgumentException("Invalid client IP");
        Objects.requireNonNull(operatedAt);
        OperationAuditContext.asAdmin(adminId, operatedAt, () -> repository.saveAndFlush(
                new OperationLog(adminId, operation.label, target.value(), clientIp, operatedAt)));
    }

    private static boolean validIp(String value) {
        if (value == null || value.length() > 45) return false;
        if (value.indexOf(':') >= 0 && value.matches("[0-9a-fA-F:.]+")) {
            try {
                InetAddress.getByName(value);
                return true;
            } catch (UnknownHostException failure) {
                return false;
            }
        }
        if (!value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
        for (String octet : value.split("\\.")) {
            if (Integer.parseInt(octet) > 255 || (octet.length() > 1 && octet.startsWith("0"))) return false;
        }
        return true;
    }
}
