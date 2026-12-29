package test.nexaluvia.ecapi.core.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Authenticated SFTP session for a single configured partner. No credentials in callers. */
public interface SftpFileClient {
    boolean exists(String path) throws IOException;

    long size(String path) throws IOException;

    InputStream open(String path) throws IOException;

    /** Consume the entire stream before returning, without taking ownership of the stream. */
    void put(String path, InputStream content, long length) throws IOException;

    List<String> list(String directory) throws IOException;

    /** Replace the destination when retrying an unmarked transfer. */
    void rename(String source, String destination) throws IOException;

    void delete(String path) throws IOException;
}
