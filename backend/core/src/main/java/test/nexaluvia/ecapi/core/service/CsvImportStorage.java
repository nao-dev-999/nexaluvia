package test.nexaluvia.ecapi.core.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.UUID;
import test.nexaluvia.ecapi.core.client.FileStorage;

/** API import copies: the original user-provided file name is never used as an object key. */
public final class CsvImportStorage {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuuMMddHHmmss")
            .withZone(ZoneId.of("Asia/Tokyo"));

    public enum Kind {
        PRODUCTS("import/products/"),
        PRICES("import/prices/");

        private final String prefix;

        Kind(String prefix) { this.prefix = prefix; }
    }

    private final FileStorage storage;

    public CsvImportStorage(FileStorage storage) {
        this.storage = Objects.requireNonNull(storage);
    }

    /** Caller has already validated the upload. Preserve the original bytes, not parsed rows. */
    public String saveOriginal(Kind kind, Path validatedFile, Instant time) throws IOException {
        Objects.requireNonNull(kind);
        String key = kind.prefix + TIME.format(time) + "_" + UUID.randomUUID().toString().replace("-", "") + ".csv";
        long length = Files.size(validatedFile);
        try (var input = Files.newInputStream(validatedFile)) {
            storage.put(key, input, length);
        }
        return key;
    }
}
