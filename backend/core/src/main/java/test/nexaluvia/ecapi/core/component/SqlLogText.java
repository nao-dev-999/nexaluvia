package test.nexaluvia.ecapi.core.component;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Diagnostic form of trusted, application-authored PostgreSQL SQL, not an SQL parser.
 * Never log bind values, literal values or comments. Unsupported/ambiguous syntax is omitted.
 * Identifiers must be trusted schema names, never interpolated user input.
 */
final class SqlLogText {
    private static final int MAX_LENGTH = 8192;
    private static final Pattern WORD = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern NUMBER = Pattern.compile("(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private static final Pattern DOLLAR = Pattern.compile("\\$(?:[A-Za-z_][A-Za-z0-9_]*)?\\$");
    private static final Pattern BIND = Pattern.compile("\\$[0-9]+");

    private SqlLogText() {}

    static String mask(String sql) {
        if (sql == null || sql.length() > MAX_LENGTH) return null;
        var out = new StringBuilder(sql.length());
        boolean started = false;
        boolean ended = false;
        int i = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                space(out);
                i++;
                continue;
            }
            if (sql.startsWith("--", i)) {
                while (i < sql.length() && sql.charAt(i) != '\n' && sql.charAt(i) != '\r') i++;
                space(out);
                continue;
            }
            if (sql.startsWith("/*", i)) {
                i = blockEnd(sql, i);
                if (i < 0) return null;
                space(out);
                continue;
            }
            if (ended) return null; // Never log multiple statements.
            if (!started) {
                int end = matchEnd(WORD, sql, i);
                if (end < 0 || !supportedVerb(sql.substring(i, end))) return null;
                started = true;
            }
            if (c == ';') {
                ended = true;
                i++;
                continue;
            }
            if (c == '\'' || c == '"') {
                int end = quoteEnd(sql, i, c);
                if (end < 0) return null;
                // Quoted identifiers can contain arbitrary strings, too.
                out.append(c == '\'' ? "?" : "\"?\"");
                i = end;
            } else if (c == '$') {
                int end = matchEnd(DOLLAR, sql, i);
                if (end >= 0) {
                    String delimiter = sql.substring(i, end);
                    int closing = sql.indexOf(delimiter, end);
                    if (closing < 0) return null;
                    i = closing + delimiter.length();
                } else {
                    i = matchEnd(BIND, sql, i);
                    if (i < 0 || (i < sql.length() && identifierPart(sql.charAt(i)))) return null;
                }
                out.append('?');
            } else if (isDigit(c) || (c == '.' && i + 1 < sql.length() && isDigit(sql.charAt(i + 1)))) {
                int end = matchEnd(NUMBER, sql, i);
                if (end < 0 || (end < sql.length() && (identifierPart(sql.charAt(end)) || sql.charAt(end) == '.'))) {
                    return null;
                }
                out.append('?');
                i = end;
            } else if (identifierPart(c)) {
                int end = matchEnd(WORD, sql, i);
                if (end < 0 || (end < sql.length() && sql.charAt(end) == '$')) return null;
                String word = sql.substring(i, end);
                // Prefixes of PostgreSQL quoted literals remain structural, never literal content.
                if (word.equalsIgnoreCase("true") || word.equalsIgnoreCase("false")) out.append('?');
                else out.append(word);
                i = end;
            } else if ("?.(),+-*/%<>=!~^|&:#[]@".indexOf(c) >= 0) {
                out.append(c);
                i++;
            } else {
                return null;
            }
        }
        return started ? out.toString().stripTrailing() : null;
    }

    private static boolean supportedVerb(String word) {
        return switch (word.toUpperCase(Locale.ROOT)) {
            case "SELECT", "INSERT", "UPDATE", "DELETE", "WITH", "CALL" -> true;
            default -> false;
        };
    }

    private static int matchEnd(Pattern pattern, String sql, int start) {
        var match = pattern.matcher(sql).region(start, sql.length());
        return match.lookingAt() ? match.end() : -1;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean identifierPart(char c) {
        return c == '_' || c == '$' || isDigit(c) || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static int quoteEnd(String sql, int start, char quote) {
        for (int i = start + 1; i < sql.length(); i++) {
            char c = sql.charAt(i);
            // Backslash interpretation depends on the literal prefix/session setting.
            if (c == '\\') return -1;
            if (c == quote) {
                if (i + 1 < sql.length() && sql.charAt(i + 1) == quote) i++;
                else return i + 1;
            }
        }
        return -1;
    }

    private static int blockEnd(String sql, int start) {
        int depth = 1;
        for (int i = start + 2; i < sql.length() - 1; i++) {
            if (sql.startsWith("/*", i)) {
                depth++;
                i++;
            } else if (sql.startsWith("*/", i)) {
                if (--depth == 0) return i + 2;
                i++;
            }
        }
        return -1;
    }

    private static void space(StringBuilder out) {
        if (!out.isEmpty() && out.charAt(out.length() - 1) != ' ') out.append(' ');
    }
}
