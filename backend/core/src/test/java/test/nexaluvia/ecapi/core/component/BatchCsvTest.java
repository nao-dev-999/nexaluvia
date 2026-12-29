package test.nexaluvia.ecapi.core.component;

import static org.junit.jupiter.api.Assertions.*;
import static test.nexaluvia.ecapi.core.component.BatchCsv.Error.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class BatchCsvTest {
    private static final List<String> HEADER = List.of("code", "name", "note");

    @Test
    void readsUtf8WithHeaderTrailingFieldsAndPhysicalLineNumbers() throws Exception {
        var rows = new ArrayList<BatchCsv.Row>();
        long count = BatchCsv.readRows(input("code,name,note\nA,日本語,\nB,,最後\n"),
                HEADER, 2, false, rows::add);
        assertEquals(2, count);
        assertEquals(2, rows.get(0).lineNumber());
        assertEquals(List.of("A", "日本語", ""), rows.get(0).values());
        assertTrue(rows.get(1).hasColumns(3));
        assertFalse(rows.get(0).toString().contains("日本語"));
    }

    @Test
    void rejectsInvalidHeaderBomAndLineEnding() {
        assertError(BatchCsv.Error.HEADER, "wrong,name,note\nA,X,Y\n");
        assertError(BatchCsv.Error.HEADER, "\ufeffcode,name,note\nA,X,Y\n");
        assertError(LINE_ENDING, "code,name,note\r\nA,X,Y\r\n");
    }

    @Test
    void rejectsMalformedUtf8RatherThanReplacingIt() {
        var malformed = new ByteArrayInputStream(new byte[]{(byte) 0xc3, 0x28});
        var failure = assertThrows(BatchCsv.FormatException.class,
                () -> BatchCsv.validate(malformed, HEADER, 10, false));
        assertEquals(ENCODING, failure.error());
    }

    @Test
    void enforcesRowLimitAndEmptyPolicy() throws Exception {
        assertEquals(1, BatchCsv.validate(input("code,name,note\nA,X,Y\n"), HEADER, 1, false));
        var failure = assertThrows(BatchCsv.FormatException.class, () -> BatchCsv.validate(
                input("code,name,note\nA,X,Y\nB,X,Y\n"), HEADER, 1, false));
        assertEquals(ROW_LIMIT, failure.error());
        assertError(EMPTY, "code,name,note\n");
        assertEquals(0, BatchCsv.validate(input("code,name,note\n"), HEADER, 0, true));
    }

    @Test
    void irregularRowsCanBeRejectedIndividuallyByCaller() throws Exception {
        var rows = new ArrayList<BatchCsv.Row>();
        BatchCsv.readRows(input("code,name,note\nA,X\nB,X,Y\n"), HEADER, 10, false, rows::add);
        assertFalse(rows.get(0).hasColumns(3));
        assertTrue(rows.get(1).hasColumns(3));
    }

    @Test
    void writesMachineCsvWithLfAndEmptyValueWithoutBom() throws Exception {
        var out = new ByteArrayOutputStream();
        BatchCsv.write(out, HEADER, List.of(Arrays.asList("A", "-1", null)), false);
        assertEquals("code,name,note\nA,-1,\n", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void spreadsheetReportWritesBomAndNeutralizesFormulaPrefixes() throws Exception {
        var out = new ByteArrayOutputStream();
        BatchCsv.write(out, List.of("a", "b", "c", "d"),
                List.of(List.of("=1", "+1", "-1", "@x")), true);
        assertEquals("\ufeffa,b,c,d\n'=1,'+1,'-1,'@x\n", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void refusesUnreplacedSeparatorsAndWrongFieldCount() {
        for (var row : List.of(List.of("A", "a,b", ""), List.of("A", "a\nb", ""), List.of("A"))) {
            var failure = assertThrows(BatchCsv.FormatException.class,
                    () -> BatchCsv.write(new ByteArrayOutputStream(), HEADER, List.of(row), false));
            assertEquals(INVALID_CELL, failure.error());
        }
    }

    private static void assertError(BatchCsv.Error expected, String value) {
        var failure = assertThrows(BatchCsv.FormatException.class,
                () -> BatchCsv.validate(input(value), HEADER, 10, false));
        assertEquals(expected, failure.error());
    }

    private static ByteArrayInputStream input(String value) {
        return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }
}
