package test.nexaluvia.ecapi.core.component;

import java.util.regex.Pattern;

/** Masks explicitly selected values, never arbitrary exception messages or payloads. */
public final class PersonalInformationMask {
    private static final String HIDDEN = "***";
    private static final Pattern LOCAL = Pattern.compile(
            "[A-Za-z0-9][A-Za-z0-9_+%-]*(\\.[A-Za-z0-9_+%-]+)*");
    private static final Pattern DOMAIN = Pattern.compile(
            "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+");

    private PersonalInformationMask() {}

    /** Preserves only the first character of a supported email local part and its domain. */
    public static String email(String value) {
        if (value == null) return null;
        if (value.length() > 254) return HIDDEN;
        int at = value.indexOf('@');
        if (at < 1 || at > 64 || at != value.lastIndexOf('@')) return HIDDEN;
        String local = value.substring(0, at);
        String domain = value.substring(at + 1);
        if (!LOCAL.matcher(local).matches() || !DOMAIN.matcher(domain).matches()) return HIDDEN;
        return local.charAt(0) + HIDDEN + "@" + domain;
    }

    /** No partial disclosure format has been defined for other personal information. */
    public static String redact(String value) {
        return value == null ? null : HIDDEN;
    }
}
