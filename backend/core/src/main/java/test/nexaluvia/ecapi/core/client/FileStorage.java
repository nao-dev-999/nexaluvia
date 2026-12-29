package test.nexaluvia.ecapi.core.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Storage of private objects in the files bucket. Implementations do not log keys or bytes. */
public interface FileStorage {
    boolean exists(String key) throws IOException;

    long size(String key) throws IOException;

    InputStream open(String key) throws IOException;

    /** Consume the entire stream; publish no partial object on failure. Caller owns the stream. */
    void put(String key, InputStream content, long length) throws IOException;

    List<String> list(String prefix) throws IOException;

    void delete(String key) throws IOException;

    /** Copy successfully before deleting the source; must be safe to repeat after a partial move. */
    void move(String source, String destination) throws IOException;
}
