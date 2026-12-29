package test.nexaluvia.ecapi.core.component;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Structured business identifiers only. Never pass request bodies, names, email or search values. */
public final class AuditTarget {
    public enum Kind { ID, ORDER, CODE, MEMBER_SEARCH, ADMIN_CHANGE }
    public enum MemberCondition {
        MEMBER_ID("memberId"), EMAIL("email"), FULL_NAME("fullName");

        final String label;
        MemberCondition(String label) { this.label = label; }
    }
    public enum AdminChange {
        CREATE("登録"), UPDATE("変更"), DISABLE("停止"), ENABLE("再開"), REINVITE("登録のやり直し");
        final String label;
        AdminChange(String label) { this.label = label; }
    }
    private final Kind kind;
    private final String value;

    private AuditTarget(Kind kind, String value) {
        this.kind = kind;
        this.value = value;
    }

    public static AuditTarget id(long id) {
        if (id <= 0) throw new IllegalArgumentException("Invalid ID");
        return new AuditTarget(Kind.ID, Long.toString(id));
    }

    public static AuditTarget order(String orderNumber) {
        if (orderNumber == null || !orderNumber.matches("[0-9]{16}")) {
            throw new IllegalArgumentException("Invalid order number");
        }
        return new AuditTarget(Kind.ORDER, orderNumber);
    }

    // The caller supplies a verified SKU/coupon master-data code, not unvalidated input.
    public static AuditTarget code(String verifiedCode) {
        if (verifiedCode == null || verifiedCode.isBlank()
                || verifiedCode.codePointCount(0, verifiedCode.length()) > 20
                || verifiedCode.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid business code");
        }
        return new AuditTarget(Kind.CODE, verifiedCode);
    }

    public static AuditTarget memberSearch(Set<MemberCondition> conditions, long total) {
        Objects.requireNonNull(conditions);
        if (total < 0) throw new IllegalArgumentException("Invalid result count");
        String names = conditions.stream().sorted().map(c -> c.label).collect(Collectors.joining(","));
        return new AuditTarget(Kind.MEMBER_SEARCH, "conditions=" + names + ";count=" + total);
    }

    public static AuditTarget adminChange(long adminId, AdminChange change) {
        return new AuditTarget(Kind.ADMIN_CHANGE, id(adminId).value + ":" + Objects.requireNonNull(change).label);
    }

    public Kind kind() { return kind; }
    public String value() { return value; }
}
