package test.nexaluvia.ecapi.core.component;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The batch wire format is unquoted UTF-8, comma-separated and LF-terminated. */
public final class BatchCsv {
    private BatchCsv() {}

    public enum Error { ENCODING, HEADER, LINE_ENDING, EMPTY, ROW_LIMIT, INVALID_CELL }

    public static final class FormatException extends IOException {
        private final Error error;

        public FormatException(Error error) {
            super(error.name());
            this.error = error;
        }

        public Error error() {
            return error;
        }
    }

    /** Logical line number includes the header. Individual row errors belong to the caller. */
    public record Row(long lineNumber, List<String> values) {
        public Row {
            values = List.copyOf(values);
        }

        public boolean hasColumns(int expected) {
            return values.size() == expected;
        }

        // Do not expose row contents when accidentally logging the record.
        @Override
        public String toString() {
            return "Row[lineNumber=" + lineNumber + ", columns=" + values.size() + "]";
        }
    }

    @FunctionalInterface
    public interface RowConsumer {
        void accept(Row row) throws IOException;
    }

    /**
     * Check the complete immutable source before applying business updates. Reopen the same
     * source for the second pass using readRows. The input stream is closed on return.
     */
    public static long validate(InputStream input, List<String> header, long maxRows,
            boolean allowEmpty) throws IOException {
        return readRows(input, header, maxRows, allowEmpty, row -> {});
    }

    /** Process one row at a time, retaining trailing empty fields; closes input. */
    public static long readRows(InputStream input, List<String> header, long maxRows,
            boolean allowEmpty, RowConsumer consumer) throws IOException {
        if (maxRows < 0 || header == null || header.isEmpty()) {
            throw new IllegalArgumentException("Invalid CSV schema");
        }
        Objects.requireNonNull(consumer);
        var expected = List.copyOf(header);
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try (var reader = new BufferedReader(new InputStreamReader(input, decoder))) {
            String first = line(reader);
            if (first == null || first.startsWith("\ufeff") || !fields(first).equals(expected)) {
                throw new FormatException(Error.HEADER);
            }
            long count = 0;
            String value;
            while ((value = line(reader)) != null) {
                if (count >= maxRows) throw new FormatException(Error.ROW_LIMIT);
                count++;
                consumer.accept(new Row(count + 1, fields(value)));
            }
            if (count == 0 && !allowEmpty) throw new FormatException(Error.EMPTY);
            return count;
        } catch (CharacterCodingException badEncoding) {
            // The exception carries no source contents.
            throw new FormatException(Error.ENCODING);
        }
    }

    private static List<String> fields(String line) {
        return Arrays.asList(line.split(",", -1));
    }

    /** BufferedReader.readLine accepts CR and CRLF, which the machine format does not. */
    private static String line(BufferedReader reader) throws IOException {
        var value = new StringBuilder();
        int c;
        while ((c = reader.read()) != -1) {
            if (c == '\r') throw new FormatException(Error.LINE_ENDING);
            if (c == '\n') return value.toString();
            value.append((char) c);
        }
        return value.isEmpty() ? null : value.toString();
    }

    /** Human spreadsheet reports use BOM and formula neutralization; machine files do not. */
    public static void write(OutputStream output, List<String> header,
            Iterable<List<String>> rows, boolean spreadsheetReport) throws IOException {
        if (header == null || header.isEmpty()) throw new IllegalArgumentException("Invalid CSV schema");
        var expected = List.copyOf(header);
        var encoder = StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try (var writer = new BufferedWriter(new OutputStreamWriter(output, encoder))) {
            if (spreadsheetReport) writer.write('\ufeff');
            writeRow(writer, expected, spreadsheetReport);
            for (var row : rows) {
                if (row.size() != expected.size()) throw new FormatException(Error.INVALID_CELL);
                writeRow(writer, row, spreadsheetReport);
            }
        } catch (CharacterCodingException badEncoding) {
            throw new FormatException(Error.ENCODING);
        }
    }

    private static void writeRow(BufferedWriter writer, List<String> values, boolean spreadsheetReport)
            throws IOException {
        var cells = new ArrayList<String>(values.size());
        for (String raw : values) {
            String cell = raw == null ? "" : raw;
            // Delimiter/newline replacement is defined per business field, not by this component.
            if (cell.indexOf(',') >= 0 || cell.indexOf('\r') >= 0 || cell.indexOf('\n') >= 0) {
                throw new FormatException(Error.INVALID_CELL);
            }
            if (spreadsheetReport && !cell.isEmpty() && "=+-@".indexOf(cell.charAt(0)) >= 0) {
                cell = "'" + cell;
            }
            cells.add(cell);
        }
        writer.write(String.join(",", cells));
        writer.write('\n');
    }
}
