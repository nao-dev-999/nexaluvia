package test.nexaluvia.ecapi.api.validation;

import java.util.Set;

/** Input-check codes defined by the API message catalog. */
public final class ValidationCode {
    private static final Set<String> CODES = Set.of(
            "V0001", "V0002", "V0003", "V0004", "V0005", "V0006", "V0008",
            "V0009", "V0010", "V0011", "V0013", "V0014", "V0016");

    private ValidationCode() {}

    public static boolean contains(String code) {
        return code != null && CODES.contains(code);
    }

    public static String forType(Class<?> type) {
        if (type == null) return null;
        if (Number.class.isAssignableFrom(type)
                || type == byte.class || type == short.class || type == int.class
                || type == long.class || type == float.class || type == double.class) {
            return "V0006";
        }
        if (type == java.time.LocalDate.class || type == java.time.LocalDateTime.class
                || type == java.time.OffsetDateTime.class) {
            return "V0013";
        }
        if (type.isEnum() || type == boolean.class || type == Boolean.class) {
            return "V0009";
        }
        return null;
    }
}
