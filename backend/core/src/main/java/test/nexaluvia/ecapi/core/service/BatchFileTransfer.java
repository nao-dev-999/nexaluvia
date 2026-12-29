package test.nexaluvia.ecapi.core.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import test.nexaluvia.ecapi.core.client.FileStorage;
import test.nexaluvia.ecapi.core.client.SftpFileClient;

/** COM0005 file protocol. Callers own job locks, retry deadlines and business transactions. */
public final class BatchFileTransfer {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("uuuuMMddHHmmss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final ZoneId JST = ZoneId.of("Asia/Tokyo");

    public enum Inbound {
        PRODUCT("product", "product", true),
        PRICE("price", "price", true),
        STOCK("stock", "stock", false),
        SHIPMENT("shipment", "shipment_result", false),
        INSPECTION("inspection", "inspection_result", false);

        private final String directory;
        private final String prefix;
        private final boolean daily;

        Inbound(String directory, String prefix, boolean daily) {
            this.directory = directory;
            this.prefix = prefix;
            this.daily = daily;
        }

        public String remoteDirectory() { return "/out/" + directory + "/"; }
        public String storagePrefix() { return "inbound/" + directory + "/"; }

        private void validate(String name) {
            int digits = daily ? 8 : 14;
            if (name == null || !name.matches(prefix + "_[0-9]{" + digits + "}\\.csv")) {
                throw new IllegalArgumentException("Invalid inbound file name");
            }
            var timestamp = name.substring(prefix.length() + 1, name.length() - 4);
            if (daily) LocalDate.parse(timestamp, DAY);
            else LocalDateTime.parse(timestamp, SECOND);
        }
    }

    public enum Outbound {
        SHIPPING("shipping_instruction"),
        SALES("sales");

        private final String name;

        Outbound(String name) { this.name = name; }
    }

    /** Same timestamp for the CSV, optional PDF, and the single completion marker. */
    public record OutboundSet(Outbound kind, String timestamp) {
        public OutboundSet {
            Objects.requireNonNull(kind);
            if (timestamp == null || !timestamp.matches("[0-9]{14}")) {
                throw new IllegalArgumentException("Invalid timestamp");
            }
            LocalDateTime.parse(timestamp, SECOND);
        }

        public static OutboundSet at(Outbound kind, Instant time) {
            return new OutboundSet(kind, SECOND.format(time.atZone(JST)));
        }

        public String csvName() { return kind.name + "_" + timestamp + ".csv"; }
        public String markerName() { return marker(csvName()); }

        public List<String> names() {
            return kind == Outbound.SHIPPING
                    ? List.of(csvName(), "delivery_note_" + timestamp + ".pdf")
                    : List.of(csvName());
        }

        public String pendingPrefix() { return prefix("pending"); }
        private String prefix(String state) { return "outbound/" + kind.name + "/" + state + "/"; }
    }

    private final FileStorage storage;
    private final SftpFileClient sftp;

    public BatchFileTransfer(FileStorage storage, SftpFileClient sftp) {
        this.storage = Objects.requireNonNull(storage);
        this.sftp = Objects.requireNonNull(sftp);
    }

    /**
     * A completed archive is not downloaded again. Existing inbound copies take precedence,
     * so the caller can resume even when the remote partner has moved the original.
     * Use the caller's per-job lock. Missing marker means not yet received.
     */
    public Optional<String> receive(Inbound kind, String name) throws IOException {
        kind.validate(name);
        String key = kind.storagePrefix() + name;
        if (storage.exists(kind.storagePrefix() + "done/" + name)) return Optional.empty();
        if (storage.exists(key)) return Optional.of(key);
        String remote = kind.remoteDirectory() + name;
        if (!sftp.exists(kind.remoteDirectory() + marker(name))) return Optional.empty();
        long length = sftp.size(remote);
        try (var content = sftp.open(remote)) {
            storage.put(key, content, length);
        }
        return Optional.of(key);
    }

    /** Only after the caller's business transaction has committed. */
    public void completeInbound(Inbound kind, String name) throws IOException {
        kind.validate(name);
        moveIfPending(kind.storagePrefix() + name, kind.storagePrefix() + "done/" + name);
    }

    /**
     * Stage the entire file set before transmission. Only new stages are permitted; recovery
     * of existing pending sets belongs to the specific batch (especially BT0016).
     */
    public void stage(OutboundSet set, Path csv, Path pdf) throws IOException {
        if ((set.kind() == Outbound.SHIPPING) != (pdf != null)) {
            throw new IllegalArgumentException("Invalid outbound file set");
        }
        var paths = pdf == null ? List.of(csv) : List.of(csv, pdf);
        var names = set.names();
        for (String name : names) {
            for (String state : List.of("pending", "sent", "invalid")) {
                if (storage.exists(set.prefix(state) + name)) {
                    throw new IOException("Outbound file set already exists");
                }
            }
        }

        var attempted = new ArrayList<String>();
        try {
            for (int i = 0; i < names.size(); i++) {
                String key = set.pendingPrefix() + names.get(i);
                long length = Files.size(paths.get(i));
                try (var input = Files.newInputStream(paths.get(i))) {
                    attempted.add(key);
                    storage.put(key, input, length);
                }
            }
        } catch (IOException failure) {
            // No network transmission has begun; remove only new copies of this attempt.
            for (String key : attempted) {
                try {
                    if (storage.exists(key)) storage.delete(key);
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    /** Remote completion may already have moved to the warehouse done directory. */
    public boolean delivered(OutboundSet set) throws IOException {
        return sftp.exists("/in/" + set.markerName())
                || (set.kind() == Outbound.SHIPPING && sftp.exists("/in/done/" + set.markerName()));
    }

    /**
     * One transmission attempt. Check completion before any upload, send all temporary
     * files, verify all byte lengths, then rename all and publish exactly one marker.
     * Never remove the pending copies here. If a marker check fails, abort rather than resend.
     */
    public void sendStaged(OutboundSet set) throws IOException {
        if (delivered(set)) return;
        var lengths = new ArrayList<Long>();
        for (String name : set.names()) {
            lengths.add(storage.size(set.pendingPrefix() + name));
        }
        for (int i = 0; i < set.names().size(); i++) {
            String name = set.names().get(i);
            try (var input = storage.open(set.pendingPrefix() + name)) {
                sftp.put("/in/" + name + ".tmp", input, lengths.get(i));
            }
        }
        for (int i = 0; i < set.names().size(); i++) {
            if (sftp.size("/in/" + set.names().get(i) + ".tmp") != lengths.get(i)) {
                throw new IOException("Outbound file size mismatch");
            }
        }
        for (String name : set.names()) {
            sftp.rename("/in/" + name + ".tmp", "/in/" + name);
        }
        try (var input = new ByteArrayInputStream(new byte[0])) {
            sftp.put("/in/" + set.markerName(), input, 0);
        }
        if (!delivered(set)) throw new IOException("Outbound completion not confirmed");
    }

    /** Caller has verified delivery and committed the corresponding DB update. */
    public void completeOutbound(OutboundSet set) throws IOException {
        for (String name : set.names()) {
            moveIfPending(set.pendingPrefix() + name, set.prefix("sent") + name);
        }
    }

    private void moveIfPending(String source, String destination) throws IOException {
        if (storage.exists(source)) storage.move(source, destination);
        else if (!storage.exists(destination)) throw new IOException("Archive source missing");
    }

    private static String marker(String csv) {
        return csv.substring(0, csv.length() - 4) + ".end";
    }
}
