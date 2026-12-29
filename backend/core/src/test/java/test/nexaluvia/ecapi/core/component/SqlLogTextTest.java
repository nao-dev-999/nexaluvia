package test.nexaluvia.ecapi.core.component;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SqlLogTextTest {
    @Test
    void preservesPreparedSqlStructure() {
        assertEquals("SELECT id FROM ec.members WHERE id = ?",
                SqlLogText.mask("SELECT id FROM ec.members WHERE id = ?"));
        assertEquals("UPDATE ec.products SET stock = ? WHERE id = ?",
                SqlLogText.mask("UPDATE ec.products SET stock = 15 WHERE id = 123"));
    }

    @Test
    void masksLiteralsCommentsAndQuotedIdentifiers() {
        assertEquals("SELECT ?, ?, ?, ?, ?, \"?\", ? FROM ec.members",
                SqlLogText.mask("/* outer /* fixture-private */ nested */ SELECT 'O''Neil', "
                        + "$tag$fixture-private$tag$, 12.34e-2, TRUE, $1, \"fixture-private\", .5"
                        + " -- fixture-private\nFROM ec.members;"));
        assertEquals("SELECT E?, B?, X?", SqlLogText.mask("SELECT E'private', B'101', X'ff'"));
    }

    @Test
    void unsupportedOrAmbiguousSqlIsOmittedRatherThanLoggedRaw() {
        assertNull(SqlLogText.mask("SELECT 'unclosed-secret"));
        assertNull(SqlLogText.mask("SELECT E'escaped\\'secret'"));
        assertNull(SqlLogText.mask("SELECT /* unclosed secret"));
        assertNull(SqlLogText.mask("SELECT $secret$unclosed"));
        assertNull(SqlLogText.mask("SELECT 0x123abc"));
        assertNull(SqlLogText.mask("SELECT 1; SELECT 'secret'"));
        assertNull(SqlLogText.mask("CREATE USER example PASSWORD 'secret'"));
        assertNull(SqlLogText.mask("SELECT " + "x".repeat(8192)));
        assertNull(SqlLogText.mask(null));
    }

    @Test
    void sequenceScopesAreIndependentAndNestedScopesRestoreTheOuterSequence() {
        assertNull(SqlLogSequence.next());
        try (var outer = SqlLogSequence.open()) {
            assertEquals(1L, SqlLogSequence.next());
            try (var inner = SqlLogSequence.open()) {
                assertEquals(1L, SqlLogSequence.next());
                assertEquals(2L, SqlLogSequence.next());
            }
            assertEquals(2L, SqlLogSequence.next());
        }
        assertNull(SqlLogSequence.next());
    }
}
